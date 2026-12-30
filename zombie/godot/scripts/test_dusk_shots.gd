extends "res://scripts/test_live_shots.gd"
func say(k: String) -> void:
	var e: Environment = game.sky.env; var w = game.modules.weather
	print("DUSK %s hours %.2f weather %s cover %.2f fog %.4f | extra %.4f dens %.4f vol %.4f inject %.2f fogcol %s e %.2f amb %.2f day %.2f moon %.2f sun %s" % [k, game.hours(), w.kind, w.cover, w.fog, game.sky.fog_extra, e.fog_density, e.volumetric_fog_density, e.volumetric_fog_ambient_inject, e.fog_light_color, e.fog_light_energy, e.ambient_light_energy, game.sky.daylight, game.sky.moon.light_energy, game.sky.sun.visible])
func _dusk() -> void:
	game.modules.sys_story._card.t = 0.0; var at := open(0); hour(17); stand(at + Vector3(1.4, 0, 5.2), at.y); aim(at + Vector3(0, 1.2, 0)); await frames(30); hour(21); await frames(100); say("a"); await snap("dusk_a", 2)
	var st = game.modules.sys_story; st.step = 6; game.objective = 3; st.shown = 2; st._place(at); st.wood = 24; st._restack(); st.light(); await frames(100); say("b"); await snap("dusk_b", 2)
	hour(23); await frames(60); say("c"); await snap("dusk_c", 2)
