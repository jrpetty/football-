class_name Torch
extends Node3D
## The flashlight as an eye sees it: held in a hand and not at the eye, softer the nearer the thing it falls on (the eye
## closes down), with light thrown back into the room from the wall it hits, and a battery that gives out by degrees.

const ARMS := 4                    # the render layer of hands and what they hold: behind the lens, so never in the beam
const FULL := 14.0

var beam: SpotLight3D
var bounce: OmniLight3D
var game
var _on := 0.0
var _near := 1.0                   # how far the eye has closed down
var _d := 20.0                     # how far off the light falls
var _aim := 14.0
var _t := 0.0
var _dip := 1.0
var _clock := 0.0

func _init(g) -> void:
	game = g
	beam = SpotLight3D.new(); beam.spot_range = 55.0; beam.spot_angle = 32.0; beam.spot_attenuation = 0.6; beam.spot_angle_attenuation = 0.75
	beam.light_color = Color(1.0, 0.96, 0.88); beam.shadow_enabled = true; beam.light_cull_mask = 0xFFFFF & ~ARMS; beam.light_energy = 0.0
	beam.light_volumetric_fog_energy = 1.6; beam.light_size = 0.02; beam.visible = false
	add_child(beam)
	bounce = OmniLight3D.new(); bounce.omni_range = 7.0; bounce.omni_attenuation = 1.0; bounce.light_specular = 0.0; bounce.light_color = Color(1.0, 0.93, 0.82)
	bounce.light_volumetric_fog_energy = 0.0; bounce.light_energy = 0.0; bounce.visible = false; bounce.top_level = true
	add_child(bounce)

## `on` with `charge` 0..100 left in it, held in the right hand or (a weapon there) the left
func update(dt: float, on: bool, charge: float, right: bool) -> void:
	_on = lerpf(_on, 1.0 if on else 0.0, 1.0 - exp(-dt * 20.0))
	beam.visible = _on > 0.004; bounce.visible = beam.visible
	if not beam.visible: return
	# Never exactly at the eye: with the tip of the cone there the renderer loses part of the beam in square tiles.
	var at := Vector3(0.17 if right else -0.17, -0.17, -0.12)
	beam.position = at if beam.position == Vector3.ZERO else beam.position.lerp(at, 1.0 - exp(-dt * 9.0))
	_aim = lerpf(_aim, clampf(_d, 1.0, 14.0), 1.0 - exp(-dt * 6.0))        # the wrist turns it to what is looked at
	beam.rotation = Vector3(atan2(0.17, _aim), atan2(beam.position.x, _aim), 0.0)
	_t -= dt
	if _t <= 0.0: _t = 0.08; _d = _reach()
	_near = lerpf(_near, clampf(pow(_d / 10.0, 1.3), 0.022, 1.0), 1.0 - exp(-dt * 7.0))
	# the last of the battery: dimmer, with short dips
	_clock += dt
	var low := clampf(charge / 15.0, 0.0, 1.0); var dip := 1.0
	if low < 1.0 and not bool(Settings.v("reduce_flash")): dip = 0.45 if sin(_clock * 7.3) + sin(_clock * 12.7 + 1.0) + sin(_clock * 3.1) > 2.1 + low * 0.7 else 1.0
	_dip = lerpf(_dip, dip, 1.0 - exp(-dt * 25.0))
	var e := _on * (0.35 + 0.65 * low) * _dip
	beam.light_energy = FULL * _near * e
	var dir := -global_basis.z
	bounce.global_position = global_position + dir * maxf(0.0, _d - 0.9)
	bounce.light_energy = 0.42 * clampf(1.0 - (_d - 6.0) / 8.0, 0.0, 1.0) * clampf(_d / 2.2, 0.06, 1.0) * e

## the middle of what the beam falls on: three rays, nearest dead included
func _reach() -> float:
	var from := global_position; var out := 0.0; var W = game.get_node("/root/WorldData")
	for a in [-0.2, 0.0, 0.2]:
		var dir: Vector3 = (-global_basis.z).rotated(Vector3.UP, a)
		var t: float = minf(float(W.raycast(from, dir, 24.0).t), W.ray_ground(from, dir, 24.0))
		out += minf(t, 24.0) * (0.5 if a == 0.0 else 0.25)
	for z in game.zombies_in_arc(from, Vector3(-global_basis.z.x, 0, -global_basis.z.z).normalized(), 9.0, 0.95): out = minf(out, maxf(0.8, from.distance_to(z.pos + Vector3(0, 1.3, 0)))); break
	return out
