extends Node
## The game may come as two downloads: the program, and a second pack with the pictures. This runs before anything else,
## finds the second one wherever it was unzipped (beside the game, one folder up, in the next folder along, in Downloads)
## and adds it. In the editor, and in a build made in one piece, there is nothing to do.
## zombie/scripts/split_pack.py makes the two parts and writes res://data_pack.txt with the name this build wants.

const NOTE := "res://data_pack.txt"
var found := ""

func _init() -> void:
	if not FileAccess.file_exists(NOTE): return
	var want := FileAccess.get_file_as_string(NOTE).strip_edges()
	for d in _places():
		var p: String = d.path_join(want)
		if FileAccess.file_exists(p) and ProjectSettings.load_resource_pack(p): found = p; return
	var say := "The second half of the game is missing.\n\nUnzip REKINDLE-2-data.zip next to the game, so that this file\n\n    %s\n\nlies beside REKINDLE.exe or in a folder next to it, then start the game again." % want
	printerr(say)
	if DisplayServer.get_name() != "headless": OS.alert(say, "REKINDLE")
	OS.kill(OS.get_process_id())          # (nothing has been drawn yet, and nothing could be)

func _places() -> Array:
	var here := OS.get_executable_path().get_base_dir(); var up := here.get_base_dir(); var out: Array = [here, up]
	var roots: Array = [here, up, OS.get_system_dir(OS.SYSTEM_DIR_DOWNLOADS), OS.get_system_dir(OS.SYSTEM_DIR_DESKTOP)]
	for r in roots:
		if String(r) == "" or not DirAccess.dir_exists_absolute(r): continue
		if not r in out: out.append(r)
		for s in DirAccess.get_directories_at(r): out.append(String(r).path_join(s))
	return out
