extends SceneTree
# dev: how much of each building's floor can be walked to from outside, through doors only / through doors and windows
func _init() -> void:
	await process_frame
	var W = root.get_node("WorldData")
	var main = load("res://main.tscn").instantiate(); root.add_child(main)
	while not main.get("booted"): await process_frame
	var N := 800
	for mode in ["doors", "all"]:
		var seen := PackedByteArray(); seen.resize(N * N)
		var q := PackedInt32Array([400 * N + 60]); var hd := 0
		for sx in range(0, N, 40):
			for sz in range(0, N, 40):
				if W.nav[sz * N + sx] == 0 and W.floor_at(sx + 0.5 - 400, sz + 0.5 - 400).is_empty() and seen[sz * N + sx] == 0:
					seen[sz * N + sx] = 1; q.append(sz * N + sx)
		while hd < q.size():
			var i := q[hd]; hd += 1
			for d in [1, -1, N, -N]:
				var j: int = i + d
				if j < 0 or j >= N * N or seen[j]: continue
				var v: int = W.nav[j]
				if v == 255: continue
				if mode == "doors" and v == 45: continue
				seen[j] = 1; q.append(j)
		var bad := 0; var tot := 0
		for f in W.info.floors:
			var a := 0; var r := 0
			var iso := []
			for x in range(int(ceil(f.x0 + 400.5)), int(floor(f.x1 + 399.5))):
				for z in range(int(ceil(f.z0 + 400.5)), int(floor(f.z1 + 399.5))):
					if W.nav[z * N + x] == 255: continue
					a += 1
					if seen[z * N + x]: r += 1
					else: iso.append([x - 400, z - 400])
			tot += 1
			if r < a * 0.97:
				bad += 1
				if mode == "doors" and OS.get_cmdline_user_args().has("--map"):
					for z in range(int(f.z0) + 397, int(f.z1) + 404):
						var line := ""
						for x in range(int(f.x0) + 397, int(f.x1) + 404):
							var v: int = W.nav[z * N + x]
							line += "#" if v == 255 else ("w" if v == 45 else ("D" if v != 0 else ("." if seen[z * N + x] else "o")))
						print("   ", line)
				print(mode, " floor b", f.b, " reach ", r, "/", a, " e.g. ", iso.slice(0, 5))
		print(mode, ": ", bad, " of ", tot, " floors not fully reachable")
	quit()
