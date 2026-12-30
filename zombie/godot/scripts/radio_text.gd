extends RefCounted
## What is on the air. Every line is spoken too (assets/voice/radio.bin, made by scripts/voice/make.py from this file).
## A line is text, or [who, text] where more than one voice is on a station. What the emergency loop says about the
## weather, the cold and the relief flight is true: sys_radio.gd picks the line that fits.

const WHO := {"auto": "bf_alice", "walt": "bm_george", "ines": "ef_dora", "dj": "am_puck", "lead": "am_onyx", "tail": "af_nova", "town": "af_heart"}

const STATIONS := [
	{"id": "loop", "freq": 87.9, "name": "Emergency Loop", "who": "auto", "fx": "machine"},
	{"id": "walt", "freq": 91.3, "name": "Somebody on the ridge", "who": "walt", "fx": "ham", "hours": [[6.5, 9.0], [17.5, 23.0]]},
	{"id": "gold", "freq": 98.5, "name": "Valley Gold", "who": "dj", "fx": "fm"},
	{"id": "convoy", "freq": 103.1, "name": "Convoy traffic", "who": "lead", "fx": "cb"},
	{"id": "town", "freq": 106.7, "name": "The settlement", "who": "town", "fx": "ham"},
]

const LOOP := {
	"intro": ["This is an automated message of the emergency broadcast service, for the valley district.", "This is an automated message. There is no operator at this station."],
	"wx_clear": ["Outlook for the coming hours. Clear skies. Visibility good. You will be seen from further away."],
	"wx_cloudy": ["Outlook for the coming hours. Broken cloud. No rain expected."],
	"wx_overcast": ["Outlook for the coming hours. Overcast. Poor light. Rain may follow."],
	"wx_rain": ["Outlook for the coming hours. Rain across the district. Collect what you can. Keep your clothing dry."],
	"wx_storm": ["Storm warning. Heavy rain and lightning in the coming hours. Remain indoors. Secure loose material."],
	"wx_snow": ["Outlook for the coming hours. Snow. Tracks will be visible, including yours."],
	"wx_blizzard": ["Blizzard warning. Do not travel. Remain where there is a fire."],
	"wx_fog": ["Outlook for the coming hours. Fog in the valley. If you cannot see them, listen."],
	"cold": ["Temperatures are below freezing. Exposure kills faster than the infected."],
	"warm": ["Temperatures are high. Unrefrigerated food will not last the day. Carry water."],
	"herd": ["Movement on the valley road. Estimate, thirty or more. If you are near the road, go indoors. Put out lights. Do not fire.", "A large group is moving along the valley road. They will pass, if nothing makes them stop. Do not make them stop."],
	"flight_today": ["A relief flight is scheduled over this district today, around midday. Follow the smoke."],
	"flight_tomorrow": ["The next relief flight is scheduled for tomorrow, around midday. Follow the smoke."],
	"flight_down": ["A relief package is on the ground in this district. Others will be looking for it."],
	"advice": ["If you have been bitten, isolate yourself. Tell someone where you are.", "Boil all water for one minute, including water that looks clean.", "Do not use a car alarm, a siren, or a firearm, unless you intend to be found.",
		"The infected respond to sound, to movement, and to smell. Wash. Bandage open wounds.", "Dispose of remains by fire or by burial. Do not leave them near a water source.", "Do not attempt to reason with the infected, including those known to you.",
		"If you have a working vehicle, disconnect the battery when it is not in use.", "This message will repeat."],
}

const STATIC := ["Nothing on this one. Only the hiss."]

## Walt Pruitt, in a fire hut on the far ridge, with a dog. By day; the last entry stays.
const WALT := [
	["Evening, valley. This is Walt. I've a radio, a stove, and a dog called Biscuit, and I can see most of you from up here.", "I can't come down and you can't come up. The road's gone at the bridge. So this will have to do.", "Here's one for nothing. They hear better than they see. Walk, don't run, and shut the door behind you."],
	["Walt again. There was a light in the town last night. If that's you, put a blanket over that window. If I can see it, so can they.", "Biscuit's caught a rabbit. He won't share. I've explained the situation to him.", "They pool, you know. You drop one, wait. There's always a second one that heard the first one fall."],
	["Morning. I watched a fox come right up to one of them, take a sniff, and trot off. It never turned its head. It was the smell, I think. The fox smelled like nothing worth having.", "You think about that. I have been.", "They've noses, is what I'm saying. Watch which way the grass leans before you go in anywhere."],
	["This is Walt. I'd a visitor on the set last night. Woman's voice, from over the pass. Weak as water. I said, say again. And she said it again.", ["ines", "Is there somebody there? My name is Ines. I am alone. Please say something."], "I've been a widower eleven years, and I put on a clean shirt to talk on the radio. Biscuit has not let it go."],
	["Evening. Ines says there's a school over there with a roof on it and thirty tins of pears. I said, that's how it starts, civilisation. Somebody with pears.", ["ines", "Thirty-one. I found another one."], "The big ones move at night. I've seen them lean on a wall until it gave up. Double your boards."],
	["Walt here. Bad night. I counted sixty on the highway, all walking the same way, like the end of a match.", "They went round. I don't know what turns them. A car alarm would have brought every one of them to your door. So, no car alarms, please.", ["ines", "Walt. Are you still there?"], "I'm still here, love."],
	["I'll tell you what I do of an evening. I look for smoke. Chimney smoke. There were two last month. There's more now.", "I don't know who you are. But I say goodnight to every one of them.", "Goodnight."],
	["This is Walt. Generator's coughing. I've about four days in the tank, if I only run it to talk, and I only run it to talk.", ["ines", "Then talk less, you foolish man."], "She worries."],
	["Three days in the tank. I've been thinking about the pass. It's nine hours in summer, for a younger man. With a dog that stops at every tree, call it fourteen.", ["ines", "Do not do this for me."], "I said, it's for the pears."],
	["Two days. I've packed the bag, and unpacked it, and packed it. Biscuit is sitting by the door with his lead in his mouth. He doesn't know where we're going. He's just very much in favour.", "If I come through your valley, I'll come at night, and I'll come quiet. Don't shoot an old man."],
	["This is the last one, valley. It's Walt. Tonight we walk.", "There's an empty cabin, south-west of the town, in the trees. I'll sleep there. What I can't carry over the pass, I'll leave in the toolbox. It's for whoever's been listening. You know who you are.", "Shut the door behind you. Goodnight. Goodnight. Goodnight."],
	["…"],
	["…"],
	[["ines", "Hello? Hello, the valley? This is Ines. I do not know if anybody listens to this."], ["ines", "There was a dog at my door this morning. A very rude dog, with a lead in his mouth."], ["ines", "And behind him, an old man, who had walked for two days, and he said: I was told there would be pears."], "Evening, valley. It's Walt. I'm sat down. We're all right."],
	["Evening, valley. It's Walt. We've eleven here now, and a stove, and Biscuit has a girlfriend. It can be done. That's all I wanted to say. It can be done.", ["ines", "Goodnight, valley."]],
]

## recorded before anybody knew, and still running
const GOLD := ["You're listening to Valley Gold. All the old ones, all day long.", "It's another beautiful Tuesday in the valley, and this one goes out to everybody stuck in traffic.", "Valley Gold. Don't touch that dial.", "Coming up on the hour, we'll have news, travel and sport. But first, this.",
	"And if you're heading to the harvest fair this weekend, take a coat, take the kids, and take it easy.", "That was for Denise, from Paul, who says he's sorry. Aren't we all, Paul.", "Valley Gold. We'll be here all night."]

const CONVOY := [
	[["lead", "Convoy Bravo to any station in the valley. We are eleven vehicles, northbound. Do not approach the column."], ["tail", "Bravo Tail. We've got people running alongside. They've got kids with them."], ["lead", "Keep moving, Tail."], ["tail", "…Copy. Keep moving."]],
	[["lead", "Bravo to any station. Bridge is out. Repeat, the bridge is out. We are turning round."], ["tail", "Bravo Lead, there's no room to turn round."], ["lead", "Then make some."]],
	[["tail", "This is Bravo Tail. We've stopped. We've switched everything off."], ["tail", "They're going past us. They're just walking past us. Nobody make a sound."]],
	[["tail", "Any station. This is what's left of Bravo. We took the trucks off the road and we opened up the back of one of them."], ["tail", "We gave it all out. The food, all of it. Lead can put me on a charge if he likes. He's handing out blankets."]],
	[["lead", "This is Bravo, signing off. We're not a convoy any more. We've eleven trucks in a circle and somebody's put a kettle on."], ["lead", "If you're on your own, stop being on your own. Bravo out."]],
	["…"],
]
## the long road (sys_story.gd): what the trucks and the ridge say once there is somebody to say it to
const BRAVO := {
	"ask": [["lead", "Bravo to anybody. We keep hearing there's a town in the valley that still has people in it. We can't find it. It's nine miles of trees."],
		["tail", "If you're there, show us something. Something big. We'll be looking after dark, from the quarry road."], ["lead", "Three nights running. One fire is an accident. Then we move on south."]],
	"one": [["tail", "Lead, do you see that? Up the valley. There's a light."], ["lead", "Somebody left something burning."], ["tail", "Nobody's left something. That's somebody."]],
	"two": [["tail", "It's there again. Same place. Second night."], ["lead", "Once is a fire. Twice is an address."], ["lead", "Bravo to the light in the valley. Give us one more, and we'll walk to it."]],
	"three": [["lead", "Bravo to the light in the valley. We see you. We're coming in on foot, at first light. Please don't shoot."], ["tail", "Tell them about the old man."],
		["walt", "Evening. It's Walt. We heard there was a fire. Ines wants to bring the pears."]],
}
const RIDGE := {
	"herd": [["walt", "Before anything else. There's a crowd of them on the road tonight. Ines counted from the top window till she ran out of numbers she liked."], ["ines", "Forty. I stopped at forty."], ["walt", "Get off the road, sit on the floor, and think about something nice. They go by. They always go by."]],
	"one": [["walt", "Evening, valley. It's Walt. Ines has called me to the window twice tonight. She says there's a new star, low down, over your way."], ["ines", "It is not a star, Walt. Stars do not smoke."]],
	"two": [["walt", "It's there again. I told her, whoever that is, they've every dead thing in the valley walking at them, and they've lit it anyway."], ["ines", "Then we should not let them do it alone."]],
}
