"""
LiveControl Laser: streams what Blender's active camera sees to LiveControl, as laser frames.

Draws Grease Pencil strokes and the edges of meshes, curves and text, as seen through the scene's camera, and sends
them over UDP many times per second. In LiveControl, add a Blender element to an Oscillabstract workspace: it outputs
the frames of one stream.

Install: Edit > Preferences > Add-ons > Install from Disk (or drag this file onto Blender), then enable it.
Use: 3D Viewport > sidebar (N) > LiveControl tab > Start streaming.

The packet format is described in BlenderReceiver.java in Oscillabstract.
"""

bl_info = {
    "name": "LiveControl Laser",
    "author": "cmbsoft",
    "version": (1, 0, 0),
    "blender": (4, 2, 0),
    "location": "3D Viewport > Sidebar > LiveControl",
    "description": "Stream Grease Pencil drawings and edges, as seen by the camera, to LiveControl as laser frames",
    "category": "Import-Export",
}

import bpy
import math
import socket
import struct
import time
from bpy.app.handlers import persistent
from bpy.props import BoolProperty, EnumProperty, FloatProperty, IntProperty, PointerProperty, StringProperty
from collections import defaultdict

# ----------------------------------------------------------------------------------------------------------------------
# Packets, see BlenderReceiver.java. Pure Python, no Blender needed.

MAGIC = b"LZBL"
VERSION = 1
MAX_NAME = 64
# 24 bytes of header + a 64 byte name + 80 points of 16 bytes stays under 1472 bytes: one UDP packet on Ethernet
POINTS_PER_PACKET = 80
_POINT = struct.Struct("<fffBBBB")


def encode_frame(stream, frame_id, scene_frame, points):
    """
    The packets of one frame.

    points: (x, y, z, red, green, blue, blanked) with x, y, z from -1 to 1 (y up) and red, green, blue from 0 to 255.
    """
    name = stream.encode("utf-8")[:MAX_NAME] or b"main"
    total = len(points)
    packets = []
    first = 0
    while True:
        chunk = points[first:first + POINTS_PER_PACKET]
        header = (MAGIC + struct.pack("<BB", VERSION, len(name)) + name
                  + struct.pack("<IfIIH", frame_id & 0xFFFFFFFF, float(scene_frame), total, first, len(chunk)))
        body = b"".join(_POINT.pack(x, y, z, _byte(r), _byte(g), _byte(b), 1 if blanked else 0)
                        for x, y, z, r, g, b, blanked in chunk)
        packets.append(header + body)
        first += len(chunk)
        if first >= total:
            return packets


def _byte(value):
    return max(0, min(255, int(round(value))))


# ----------------------------------------------------------------------------------------------------------------------
# Paths to laser points. Pure Python, no Blender needed.

def chain_edges(edges):
    """
    Joins edges (pairs of vertex indices) into as few paths (lists of vertex indices) as it easily can, so the laser
    doesn't have to blank between every edge.
    """
    neighbours = defaultdict(list)
    for index, (a, b) in enumerate(edges):
        neighbours[a].append((b, index))
        neighbours[b].append((a, index))
    used = [False] * len(edges)

    def next_edge(vertex):
        for other, index in neighbours[vertex]:
            if not used[index]:
                return other, index
        return None

    # Paths start best at the ends of lines: dead ends first, then vertices with an odd number of edges
    starts = sorted(neighbours, key=lambda vertex: (len(neighbours[vertex]) != 1, len(neighbours[vertex]) % 2 == 0))
    paths = []
    for start in starts:
        step = next_edge(start)
        while step is not None:
            path = [start]
            while step is not None:
                other, index = step
                used[index] = True
                path.append(other)
                step = next_edge(other)
            paths.append(path)
            step = next_edge(start)
    return paths


def order_runs(runs):
    """
    Puts runs (lists of (x, y, z, colour) points) in an order that keeps the blanked jumps between them short, turning
    runs around where that helps.
    """
    left = [run for run in runs if run]
    ordered = []
    x, y = 0.0, 0.0
    while left:
        best, best_distance, best_reversed = 0, math.inf, False
        for index, run in enumerate(left):
            for reverse, point in ((False, run[0]), (True, run[-1])):
                distance = (point[0] - x) ** 2 + (point[1] - y) ** 2
                if distance < best_distance:
                    best, best_distance, best_reversed = index, distance, reverse
        run = left.pop(best)
        if best_reversed:
            run = run[::-1]
        ordered.append(run)
        x, y = run[-1][0], run[-1][1]
    return ordered


def runs_to_points(runs, blank_points, dwell_points):
    """
    Laser points of runs: blanked points to get to the start of each run, then its points lit, with the last one
    repeated to give the mirrors time to get there.
    """
    points = []
    for run in runs:
        x, y, z, _ = run[0]
        for _ in range(max(1, blank_points)):
            points.append((x, y, z, 0, 0, 0, True))
        for x, y, z, (r, g, b) in run:
            points.append((x, y, z, r, g, b, False))
        x, y, z, (r, g, b) = run[-1]
        for _ in range(dwell_points):
            points.append((x, y, z, r, g, b, False))
    return points


def linear_to_srgb(value):
    value = max(0.0, min(1.0, value))
    if value <= 0.0031308:
        return value * 12.92
    return 1.055 * value ** (1 / 2.4) - 0.055


def to_rgb255(colour):
    """Blender's (scene linear) colour as 0 to 255 for the laser."""
    return tuple(linear_to_srgb(channel) * 255 for channel in colour[:3])


# ----------------------------------------------------------------------------------------------------------------------
# What the camera sees

MESH_LIKE = {"MESH", "CURVE", "FONT", "SURFACE", "META"}


class CameraView:
    """Projects world positions the way the scene's camera sees them, to -1..1 with the render's proportions kept."""

    def __init__(self, scene, camera, depsgraph, hide_occluded):
        from bpy_extras.object_utils import world_to_camera_view
        self.world_to_camera_view = world_to_camera_view
        self.scene = scene
        self.camera = camera
        self.depsgraph = depsgraph
        self.hide_occluded = hide_occluded
        render = scene.render
        width = render.resolution_x * render.pixel_aspect_x
        height = render.resolution_y * render.pixel_aspect_y
        self.aspect = width / height if height else 1.0
        data = camera.data
        self.clip_start = data.clip_start
        self.clip_end = data.clip_end
        matrix = camera.matrix_world
        self.position = matrix.translation.copy()
        self.forward = (matrix.to_3x3() @ _vector((0.0, 0.0, -1.0))).normalized()
        self.orthographic = data.type == "ORTHO"

    def project(self, point):
        """(x, y, z) from -1 to 1 (y up), or None when the point is behind the camera or outside its view."""
        view = self.world_to_camera_view(self.scene, self.camera, point)
        if view.z < self.clip_start or view.z > self.clip_end:
            return None
        x = view.x * 2 - 1
        y = view.y * 2 - 1
        if self.aspect >= 1:
            y /= self.aspect
        else:
            x *= self.aspect
        if abs(x) > 1 or abs(y) > 1:
            return None
        depth = (view.z - self.clip_start) / max(1e-9, self.clip_end - self.clip_start)
        return x, y, depth * 2 - 1

    def is_visible(self, point):
        """Whether nothing is between the camera and the point."""
        if not self.hide_occluded:
            return True
        if self.orthographic:
            distance = (point - self.position).dot(self.forward)
            origin = point - self.forward * distance
            direction = self.forward
        else:
            offset = point - self.position
            distance = offset.length
            if distance < 1e-9:
                return True
            origin = self.position
            direction = offset / distance
        # A bit short of the point, so the surface the edge lies on doesn't hide it
        reach = distance * 0.999 - 1e-4
        if reach <= 0:
            return True
        hit = self.scene.ray_cast(self.depsgraph, origin, direction, distance=reach)[0]
        return not hit

    def facing_camera(self, centre, normal):
        towards = -self.forward if self.orthographic else self.position - centre
        return normal.dot(towards) > 0


def _vector(values):
    from mathutils import Vector
    return Vector(values)


def path_to_runs(view, path, spacing):
    """
    The parts of a path (list of (world position, rgb)) that the camera sees, as runs of (x, y, z, rgb): the path is
    split up into points about spacing apart on the laser, and points that are hidden or outside the view are left out.
    """
    runs = []
    run = []

    def add(position, colour):
        nonlocal run
        projected = view.project(position) if view.is_visible(position) else None
        if projected is None:
            if len(run) > 1:
                runs.append(run)
            run = []
        else:
            run.append((projected[0], projected[1], projected[2], colour))

    if not path:
        return runs
    add(*path[0])
    for (start, colour_a), (end, colour_b) in zip(path, path[1:]):
        a = view.project(start)
        b = view.project(end)
        if a is not None and b is not None:
            length = math.hypot(b[0] - a[0], b[1] - a[1])
        else:
            # Partly out of view: split finely enough to find where it leaves
            length = 2.0
        steps = max(1, math.ceil(length / spacing))
        for step in range(1, steps + 1):
            t = step / steps
            add(start.lerp(end, t), colour_b if t > 0.5 else colour_a)
    if len(run) > 1:
        runs.append(run)
    return runs


def grease_pencil_paths(obj, depsgraph):
    """Strokes of a Grease Pencil object as paths: lists of (world position, rgb)."""
    paths = []
    try:
        data = obj.evaluated_get(depsgraph).data
    except (AttributeError, RuntimeError):
        data = obj.data
    materials = [slot.material for slot in obj.material_slots]

    def stroke_colour(index):
        material = materials[index] if 0 <= index < len(materials) else None
        style = getattr(material, "grease_pencil", None)
        if style is None:
            return (1.0, 1.0, 1.0, 1.0), True
        if style.show_stroke:
            return tuple(style.color), True
        # Only filled: the laser draws its outline in the fill colour
        return tuple(style.fill_color), style.show_fill

    for layer in data.layers:
        if layer.hide:
            continue
        if obj.type == "GREASEPENCIL":
            # Grease Pencil v3, Blender 4.3 and later
            frame = layer.current_frame()
            strokes = frame.drawing.strokes if frame is not None and frame.drawing is not None else []
            layer_matrix = getattr(layer, "matrix_local", None)
        else:
            # Legacy Grease Pencil, up to Blender 4.2
            frame = layer.active_frame
            strokes = frame.strokes if frame is not None else []
            layer_matrix = getattr(layer, "matrix_layer", None)
        matrix = obj.matrix_world @ layer_matrix if layer_matrix is not None else obj.matrix_world
        for stroke in strokes:
            base, shown = stroke_colour(stroke.material_index)
            if not shown:
                continue
            path = []
            for point in stroke.points:
                position = point.position if hasattr(point, "position") else point.co
                tint = getattr(point, "vertex_color", None)
                colour = base[:3]
                if tint is not None and tint[3] > 0:
                    colour = tuple(c * (1 - tint[3]) + t * tint[3] for c, t in zip(colour, tint[:3]))
                opacity = getattr(point, "opacity", None)
                if opacity is None:
                    opacity = getattr(point, "strength", 1.0)
                colour = tuple(c * opacity for c in colour)
                path.append((matrix @ _vector(position), to_rgb255(colour)))
            cyclic = getattr(stroke, "cyclic", getattr(stroke, "use_cyclic", False))
            if cyclic and len(path) > 2:
                path.append(path[0])
            paths.append(path)
    return paths


def mesh_paths(obj, depsgraph, view, settings):
    """Edges of a mesh, curve, text... object as paths: lists of (world position, rgb)."""
    if settings.mesh_colour == "OBJECT":
        colour = to_rgb255(obj.color)
    elif settings.mesh_colour == "MATERIAL" and obj.active_material is not None:
        colour = to_rgb255(obj.active_material.diffuse_color)
    else:
        colour = (255, 255, 255)
    evaluated = obj.evaluated_get(depsgraph)
    try:
        mesh = evaluated.to_mesh()
    except RuntimeError:
        return []
    if mesh is None:
        return []
    try:
        matrix = obj.matrix_world
        positions = [matrix @ vertex.co for vertex in mesh.vertices]
        all_edges = [tuple(edge.vertices) for edge in mesh.edges]
        if settings.edge_mode == "ALL":
            edges = all_edges
        else:
            edges = feature_edges(mesh, matrix, all_edges, view, settings.feature_angle)
    finally:
        evaluated.to_mesh_clear()
    return [[(positions[index], colour) for index in path] for path in chain_edges(edges)]


def feature_edges(mesh, matrix, edges, view, angle):
    """
    The edges that make a drawing: loose and open edges, edges between faces at an angle (creases), and outlines (edges
    between a face that faces the camera and one that doesn't).
    """
    normal_matrix = matrix.to_3x3().inverted_safe().transposed()
    faces_of = defaultdict(list)
    facing = []
    normals = []
    for polygon in mesh.polygons:
        normal = (normal_matrix @ polygon.normal).normalized()
        normals.append(normal)
        facing.append(view.facing_camera(matrix @ polygon.center, normal))
        for key in polygon.edge_keys:
            faces_of[tuple(sorted(key))].append(polygon.index)
    threshold = math.cos(angle)
    result = []
    for edge in edges:
        faces = faces_of.get(tuple(sorted(edge)), [])
        if len(faces) != 2:
            result.append(edge)
            continue
        a, b = faces
        if facing[a] != facing[b] or normals[a].dot(normals[b]) < threshold:
            result.append(edge)
    return result


def collect_points(context, settings):
    """The laser points of what the camera sees now, and a status text."""
    scene = context.scene
    camera = scene.camera
    if camera is None:
        return [], "The scene has no camera"
    depsgraph = context.evaluated_depsgraph_get()
    view = CameraView(scene, camera, depsgraph, settings.hide_occluded)
    if settings.collection is not None:
        objects = settings.collection.all_objects
    else:
        objects = scene.objects
    runs = []
    for obj in objects:
        try:
            if not obj.visible_get():
                continue
        except RuntimeError:
            continue
        if obj.type in {"GREASEPENCIL", "GPENCIL"}:
            if not settings.include_grease_pencil:
                continue
            paths = grease_pencil_paths(obj, depsgraph)
        elif obj.type in MESH_LIKE:
            if not settings.include_meshes:
                continue
            paths = mesh_paths(obj, depsgraph, view, settings)
        else:
            continue
        for path in paths:
            runs.extend(path_to_runs(view, path, settings.spacing))
    if settings.order_paths:
        runs = order_runs(runs)
    points = runs_to_points(runs, settings.blank_points, settings.dwell_points)
    if len(points) > settings.max_points:
        return points[:settings.max_points], f"Too many points: {len(points)}, sending {settings.max_points}"
    return points, f"{len(points)} points"


# ----------------------------------------------------------------------------------------------------------------------
# Streaming

class _Streamer:
    socket = None
    address = None
    frame_id = 0
    dirty = True
    status = "Not streaming"
    cached_points = []


_streamer = _Streamer()


def is_streaming():
    return _streamer.socket is not None


def start_streaming(settings):
    stop_streaming()
    try:
        address = socket.getaddrinfo(settings.host, settings.port, socket.AF_INET, socket.SOCK_DGRAM)[0][4]
    except OSError as error:
        _streamer.status = f"Can't find {settings.host}: {error}"
        return False
    sender = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sender.setblocking(False)
    _streamer.socket = sender
    _streamer.address = address
    # Counting from the clock, so LiveControl takes the frames as new ones also after Blender was restarted
    _streamer.frame_id = int(time.time() * 1000) & 0xFFFFFFFF
    _streamer.dirty = True
    _streamer.status = "Starting"
    if not bpy.app.timers.is_registered(_tick):
        bpy.app.timers.register(_tick, first_interval=0.0, persistent=True)
    return True


def stop_streaming():
    if _streamer.socket is not None:
        # An empty frame, so the laser doesn't keep showing the last drawing
        try:
            for packet in encode_frame(_current_stream(), _streamer.frame_id + 1, 0, []):
                _streamer.socket.sendto(packet, _streamer.address)
        except OSError:
            pass
        _streamer.socket.close()
    _streamer.socket = None
    _streamer.cached_points = []
    _streamer.status = "Not streaming"
    if bpy.app.timers.is_registered(_tick):
        bpy.app.timers.unregister(_tick)


def _current_stream():
    scene = bpy.context.scene
    return scene.livecontrol.stream if scene is not None else "main"


def _tick():
    if _streamer.socket is None:
        return None
    context = bpy.context
    scene = context.scene
    if scene is None:
        return 0.5
    settings = scene.livecontrol
    try:
        if _streamer.dirty:
            _streamer.dirty = False
            points, status = collect_points(context, settings)
            _streamer.status = status
            _streamer.cached_points = points
        # Sent again and again also when nothing changed: a lost packet is made up for, and LiveControl knows
        # Blender is still there
        _streamer.frame_id = (_streamer.frame_id + 1) & 0xFFFFFFFF
        packets = encode_frame(settings.stream, _streamer.frame_id, scene.frame_current,
                               _streamer.cached_points)
        for packet in packets:
            try:
                _streamer.socket.sendto(packet, _streamer.address)
            except BlockingIOError:
                break
    except OSError as error:
        _streamer.status = f"Can't send: {error}"
    except Exception as error:  # Keep streaming whatever goes wrong in one frame, and show it
        _streamer.status = f"Problem: {error}"
    _redraw_panels()
    return 1.0 / max(1, settings.rate)


def _redraw_panels():
    window_manager = bpy.context.window_manager
    if window_manager is None:
        return
    for window in window_manager.windows:
        for area in window.screen.areas:
            if area.type == "VIEW_3D":
                for region in area.regions:
                    if region.type == "UI":
                        region.tag_redraw()


@persistent
def _on_change(*_):
    _streamer.dirty = True


@persistent
def _on_load(*_):
    stop_streaming()


# ----------------------------------------------------------------------------------------------------------------------
# UI

def _changed(self, context):
    _streamer.dirty = True


def _target_changed(self, context):
    if is_streaming():
        start_streaming(self)


class LIVECONTROL_Settings(bpy.types.PropertyGroup):
    host: StringProperty(name="Host", default="127.0.0.1", update=_target_changed,
                         description="The computer LiveControl runs on")
    port: IntProperty(name="Port", default=7400, min=1, max=65535, update=_target_changed,
                      description="The UDP port LiveControl listens on for Blender (blenderInputPort in its settings)")
    stream: StringProperty(name="Stream", default="main",
                           description="Name of these frames: pick it in the Blender element in LiveControl")
    rate: IntProperty(name="Frames per second", default=30, min=1, max=120,
                      description="How often frames are sent")
    collection: PointerProperty(name="Collection", type=bpy.types.Collection, update=_changed,
                                description="Draw only what's in this collection; everything visible when empty")
    include_grease_pencil: BoolProperty(name="Grease Pencil", default=True, update=_changed)
    include_meshes: BoolProperty(name="Meshes, curves, text", default=True, update=_changed)
    edge_mode: EnumProperty(
        name="Edges",
        items=[("FEATURE", "Outlines and creases", "Outlines, open edges and edges between faces at an angle"),
               ("ALL", "All edges", "The whole wireframe")],
        default="FEATURE", update=_changed)
    feature_angle: FloatProperty(name="Crease angle", default=math.radians(30), min=0, max=math.pi, subtype="ANGLE",
                                 update=_changed,
                                 description="Edges between faces at a sharper angle than this are drawn")
    hide_occluded: BoolProperty(name="Hide lines behind surfaces", default=False, update=_changed,
                                description="Leave out what's hidden behind meshes (slower)")
    mesh_colour: EnumProperty(
        name="Colour",
        items=[("OBJECT", "Object colour", "Object properties > Viewport Display > Color (can be animated)"),
               ("MATERIAL", "Material", "The viewport colour of the active material"),
               ("WHITE", "White", "")],
        default="OBJECT", update=_changed)
    spacing: FloatProperty(name="Point spacing", default=0.04, min=0.005, max=0.5, update=_changed,
                           description="Distance between points along lines, the laser's frame being 2 wide")
    blank_points: IntProperty(name="Blanked points", default=3, min=1, max=50, update=_changed,
                              description="Blanked points to move to the start of each line")
    dwell_points: IntProperty(name="Corner points", default=1, min=0, max=50, update=_changed,
                              description="Extra points at the end of each line")
    max_points: IntProperty(name="Maximum points", default=4000, min=10, max=100000, update=_changed)
    order_paths: BoolProperty(name="Order lines", default=True, update=_changed,
                              description="Draw the lines in an order that keeps the jumps between them short")


class LIVECONTROL_OT_toggle(bpy.types.Operator):
    bl_idname = "livecontrol.toggle_streaming"
    bl_label = "Start or stop streaming to LiveControl"

    def execute(self, context):
        if is_streaming():
            stop_streaming()
        elif not start_streaming(context.scene.livecontrol):
            self.report({"ERROR"}, _streamer.status)
            return {"CANCELLED"}
        return {"FINISHED"}


class LIVECONTROL_PT_panel(bpy.types.Panel):
    bl_label = "LiveControl"
    bl_space_type = "VIEW_3D"
    bl_region_type = "UI"
    bl_category = "LiveControl"

    def draw(self, context):
        settings = context.scene.livecontrol
        layout = self.layout
        streaming = is_streaming()
        layout.operator(LIVECONTROL_OT_toggle.bl_idname, text="Stop streaming" if streaming else "Start streaming",
                        icon="PAUSE" if streaming else "PLAY", depress=streaming)
        layout.label(text=_streamer.status, icon="INFO")
        if context.scene.camera is None:
            layout.label(text="Set a scene camera: that's what the laser shows", icon="ERROR")

        column = layout.column(align=True)
        column.prop(settings, "host")
        column.prop(settings, "port")
        column.prop(settings, "stream")
        column.prop(settings, "rate")

        box = layout.box()
        box.label(text="What to draw")
        box.prop(settings, "collection")
        row = box.row(align=True)
        row.prop(settings, "include_grease_pencil", toggle=True)
        row.prop(settings, "include_meshes", toggle=True)
        box.prop(settings, "edge_mode")
        if settings.edge_mode == "FEATURE":
            box.prop(settings, "feature_angle")
        box.prop(settings, "mesh_colour")
        box.prop(settings, "hide_occluded")

        box = layout.box()
        box.label(text="Laser")
        box.prop(settings, "spacing")
        box.prop(settings, "blank_points")
        box.prop(settings, "dwell_points")
        box.prop(settings, "max_points")
        box.prop(settings, "order_paths")


_classes = (LIVECONTROL_Settings, LIVECONTROL_OT_toggle, LIVECONTROL_PT_panel)


def register():
    for cls in _classes:
        bpy.utils.register_class(cls)
    bpy.types.Scene.livecontrol = PointerProperty(type=LIVECONTROL_Settings)
    bpy.app.handlers.depsgraph_update_post.append(_on_change)
    bpy.app.handlers.frame_change_post.append(_on_change)
    bpy.app.handlers.load_pre.append(_on_load)


def unregister():
    stop_streaming()
    for handlers, handler in ((bpy.app.handlers.depsgraph_update_post, _on_change),
                              (bpy.app.handlers.frame_change_post, _on_change),
                              (bpy.app.handlers.load_pre, _on_load)):
        if handler in handlers:
            handlers.remove(handler)
    del bpy.types.Scene.livecontrol
    for cls in reversed(_classes):
        bpy.utils.unregister_class(cls)


if __name__ == "__main__":
    register()
