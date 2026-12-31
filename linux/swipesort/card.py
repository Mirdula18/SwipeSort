"""The card: holds the preview, follows the mouse when dragged, flies off when an action is chosen."""

from __future__ import annotations

from collections.abc import Callable

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Gsk", "4.0")
gi.require_version("Graphene", "1.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, GLib, Graphene, Gsk, Gtk

THRESHOLD = 0.28      # share of the width to drag for keep/delete
UP_THRESHOLD = 0.22   # share of the height to drag up for move
MAX_ROTATION = 10.0
DRAG_START = 12       # pixels before a press becomes a drag (so clicks on video controls still work)


class Card(Gtk.Widget):
    """[on_swipe("K"|"D"|"M")] is called when the user drags the card past a threshold."""

    def __init__(self, child: Gtk.Widget, on_swipe: Callable[[str], None]):
        super().__init__()
        self.set_hexpand(True)
        self.set_vexpand(True)
        self.add_css_class("card-frame")
        self.on_swipe = on_swipe
        self.dx = 0.0
        self.dy = 0.0
        self.enabled = True
        self.dragging = False

        self.overlay = Gtk.Overlay()
        self.overlay.add_css_class("swipe-card")
        self.overlay.set_overflow(Gtk.Overflow.HIDDEN)
        self.overlay.set_child(child)
        self.stamp = Gtk.Label(halign=Gtk.Align.CENTER, valign=Gtk.Align.START, margin_top=40, can_target=False)
        self.stamp.add_css_class("stamp")
        self.stamp.set_opacity(0)
        self.overlay.add_overlay(self.stamp)
        self.overlay.set_parent(self)

        drag = Gtk.GestureDrag()
        drag.set_propagation_phase(Gtk.PropagationPhase.CAPTURE)
        drag.connect("drag-begin", self._begin)
        drag.connect("drag-update", self._update)
        drag.connect("drag-end", self._end)
        self.add_controller(drag)
        self.drag = drag
        self.animation: Adw.Animation | None = None

    # ---- Layout ------------------------------------------------------------------------

    def do_measure(self, orientation, for_size):
        return self.overlay.measure(orientation, for_size)[:2] + (-1, -1)

    def do_size_allocate(self, width, height, baseline):
        rot = max(-MAX_ROTATION, min(MAX_ROTATION, self.dx / max(width, 1) * MAX_ROTATION * 2.2))
        t = Gsk.Transform.new()
        t = t.translate(Graphene.Point().init(width / 2 + self.dx, height / 2 + self.dy))
        t = t.rotate(rot)
        t = t.translate(Graphene.Point().init(-width / 2, -height / 2))
        self.overlay.allocate(width, height, baseline, t)

    def do_unroot(self):
        if self.animation:
            self.animation.skip()
        Gtk.Widget.do_unroot(self)

    def dispose_child(self):
        self.overlay.unparent()

    # ---- Position and stamp ------------------------------------------------------------

    def set_offset(self, dx: float, dy: float):
        self.dx, self.dy = dx, dy
        w = max(self.get_width(), 1)
        h = max(self.get_height(), 1)
        px, py = dx / (w * THRESHOLD), -dy / (h * UP_THRESHOLD)
        if abs(px) >= py:
            self._stamp("KEEP" if px > 0 else "DELETE", min(1.0, abs(px)))
        else:
            self._stamp("MOVE", min(1.0, py))
        self.queue_allocate()

    def _stamp(self, text: str, strength: float):
        css = {"KEEP": "keep", "DELETE": "delete", "MOVE": "move"}[text]
        if self.stamp.get_label() != text:
            self.stamp.set_label(text)
            for c in ("keep", "delete", "move"):
                self.stamp.remove_css_class(c)
            self.stamp.add_css_class(css)
        self.stamp.set_opacity(0 if strength < 0.15 else strength)

    def fly_off(self, action: str, done: Callable[[], None]):
        """Animates the card away (keep = right, delete = left, move = up), then calls [done]."""
        if self.animation:
            self.animation.skip()
        w, h = max(self.get_width(), 400), max(self.get_height(), 300)
        sx, sy = self.dx, self.dy
        tx, ty = {"K": (w * 1.4, sy), "D": (-w * 1.4, sy), "M": (sx, -h * 1.3)}[action]
        self._stamp({"K": "KEEP", "D": "DELETE", "M": "MOVE"}[action], 1.0)

        def step(v):
            self.dx = sx + (tx - sx) * v
            self.dy = sy + (ty - sy) * v
            self.queue_allocate()

        anim = Adw.TimedAnimation.new(self, 0, 1, 200, Adw.CallbackAnimationTarget.new(step))
        anim.set_easing(Adw.Easing.EASE_IN_CUBIC)
        finished = False

        def finish(*_):
            nonlocal finished
            if not finished:
                finished = True
                done()
            return False

        anim.connect("done", finish)
        self.animation = anim
        anim.play()
        # Animations only run while the window is being drawn (not when it is on another workspace,
        # for example). Never let a stalled animation block the keys: finish it after 0.4 s anyway.
        GLib.timeout_add(400, finish)

    def spring_back(self):
        sx, sy = self.dx, self.dy

        def step(v):
            self.set_offset(sx * (1 - v), sy * (1 - v))

        anim = Adw.SpringAnimation.new(self, 0, 1, Adw.SpringParams.new(0.7, 1, 400),
                                       Adw.CallbackAnimationTarget.new(step))
        anim.set_clamp(False)
        self.animation = anim
        anim.play()

    # ---- Mouse drag --------------------------------------------------------------------

    def _begin(self, gesture, _x, _y):
        self.dragging = False
        if not self.enabled:
            gesture.set_state(Gtk.EventSequenceState.DENIED)

    def _update(self, gesture, ox, oy):
        if not self.enabled:
            return
        if not self.dragging:
            if abs(ox) < DRAG_START and abs(oy) < DRAG_START:
                return
            self.dragging = True
            gesture.set_state(Gtk.EventSequenceState.CLAIMED)
            if self.animation:
                self.animation.pause()
        self.set_offset(ox, oy)

    def _end(self, _gesture, ox, oy):
        if not self.dragging or not self.enabled:
            return
        self.dragging = False
        w, h = max(self.get_width(), 1), max(self.get_height(), 1)
        if ox > w * THRESHOLD:
            self.on_swipe("K")
        elif ox < -w * THRESHOLD:
            self.on_swipe("D")
        elif oy < -h * UP_THRESHOLD:
            self.spring_back()
            self.on_swipe("M")
        else:
            self.spring_back()
