extends RefCounted
## The words and tables behind the things people left in their houses: what furniture comes apart into, what was in
## the post, and what the television still has to say.

## kind -> {name, tool (any of these tags), secs, get {item: n}, skill, noise, heavy (1 light .. 3 two-handed, slow), carry}
const APART := {
	"sofa": {"name": "Sofa", "tools": ["knife", "saw", "pry"], "secs": 6.0, "get": {"cloth": 4, "plank": 2, "nails": 5, "scrap_metal": 1}, "skill": "carpentry", "noise": 9.0, "heavy": 3},
	"armchair": {"name": "Armchair", "tools": ["knife", "saw", "pry"], "secs": 4.5, "get": {"cloth": 2, "leather": 1, "plank": 1, "nails": 3}, "skill": "carpentry", "noise": 8.0, "heavy": 2},
	"chair": {"name": "Chair", "tools": ["hammer", "saw", "pry", "axe"], "secs": 2.5, "get": {"plank": 1, "nails": 2}, "skill": "carpentry", "noise": 9.0, "heavy": 1},
	"bench": {"name": "Bench", "tools": ["saw", "pry", "axe"], "secs": 4.0, "get": {"plank": 3, "screws": 4}, "skill": "carpentry", "noise": 10.0, "heavy": 2},
	"table": {"name": "Table", "tools": ["hammer", "saw", "pry", "axe"], "secs": 4.5, "get": {"plank": 4, "nails": 6}, "skill": "carpentry", "noise": 11.0, "heavy": 2},
	"desk": {"name": "Desk", "tools": ["screwdriver", "saw", "pry"], "secs": 5.0, "get": {"plank": 4, "screws": 6}, "skill": "carpentry", "noise": 9.0, "heavy": 3},
	"dresser": {"name": "Dresser", "tools": ["hammer", "saw", "pry"], "secs": 5.0, "get": {"plank": 4, "nails": 6}, "skill": "carpentry", "noise": 10.0, "heavy": 3},
	"wardrobe": {"name": "Wardrobe", "tools": ["hammer", "saw", "pry"], "secs": 6.0, "get": {"plank": 5, "nails": 8}, "skill": "carpentry", "noise": 11.0, "heavy": 3},
	"bookshelf": {"name": "Bookshelf", "tools": ["hammer", "saw", "pry"], "secs": 5.0, "get": {"plank": 5, "nails": 6}, "skill": "carpentry", "noise": 10.0, "heavy": 3},
	"bed": {"name": "Bed", "tools": ["saw", "pry", "wrench"], "secs": 6.0, "get": {"plank": 3, "nails": 4, "cloth": 4, "scrap_metal": 1}, "skill": "carpentry", "noise": 9.0, "heavy": 3},
	"hospital_bed": {"name": "Hospital Bed", "tools": ["wrench"], "secs": 6.0, "get": {"scrap_metal": 4, "steel_pipe": 2, "cloth": 2, "rubber": 1}, "skill": "engineering", "noise": 12.0, "heavy": 3},
	"counter": {"name": "Kitchen Counter", "tools": ["hammer", "saw", "pry"], "secs": 5.0, "get": {"plank": 4, "nails": 5, "stone": 1}, "skill": "carpentry", "noise": 11.0, "heavy": 3},
	"sink_counter": {"name": "Kitchen Sink", "tools": ["wrench"], "secs": 6.0, "get": {"plank": 3, "steel_pipe": 1, "scrap_metal": 2, "rubber": 1}, "skill": "engineering", "noise": 11.0, "heavy": 3},
	"stove": {"name": "Stove", "tools": ["screwdriver", "wrench"], "secs": 7.0, "get": {"sheet_metal": 2, "scrap_metal": 2, "electronics": 1, "wire": 2, "glass": 1}, "skill": "engineering", "noise": 11.0, "heavy": 3},
	"fridge": {"name": "Fridge", "tools": ["screwdriver", "wrench"], "secs": 8.0, "get": {"sheet_metal": 2, "motor": 1, "plastic": 2, "rubber": 1, "wire": 2}, "skill": "engineering", "noise": 11.0, "heavy": 3},
	"tv_stand": {"name": "Television", "tools": ["screwdriver"], "secs": 5.0, "get": {"electronics": 2, "wire": 2, "glass": 1, "plastic": 1, "plank": 1}, "skill": "engineering", "noise": 6.0, "heavy": 2},
	"toilet": {"name": "Toilet", "tools": ["wrench"], "secs": 5.0, "get": {"steel_pipe": 1, "rubber": 1, "scrap_metal": 1}, "skill": "engineering", "noise": 9.0, "heavy": 2},
	"bathtub": {"name": "Bathtub", "tools": ["wrench"], "secs": 8.0, "get": {"steel_pipe": 2, "scrap_metal": 4, "rubber": 1}, "skill": "engineering", "noise": 12.0, "heavy": 3},
	"medical_cabinet": {"name": "Medicine Cabinet", "tools": ["screwdriver", "pry"], "secs": 4.0, "get": {"sheet_metal": 1, "screws": 4, "glass": 1}, "skill": "engineering", "noise": 7.0, "heavy": 2},
	"filing_cabinet": {"name": "Filing Cabinet", "tools": ["wrench", "pry", "screwdriver"], "secs": 5.0, "get": {"sheet_metal": 2, "screws": 6}, "skill": "engineering", "noise": 12.0, "heavy": 3},
	"locker": {"name": "Locker", "tools": ["wrench", "pry"], "secs": 5.0, "get": {"sheet_metal": 3, "screws": 4}, "skill": "engineering", "noise": 13.0, "heavy": 3},
	"shop_shelf": {"name": "Shop Shelf", "tools": ["wrench", "screwdriver"], "secs": 5.0, "get": {"sheet_metal": 2, "scrap_metal": 2, "screws": 6}, "skill": "engineering", "noise": 13.0, "heavy": 3},
	"shelf": {"name": "Shelf", "tools": ["hammer", "saw", "pry"], "secs": 4.0, "get": {"plank": 3, "nails": 4}, "skill": "carpentry", "noise": 9.0, "heavy": 2},
	"checkout": {"name": "Checkout", "tools": ["screwdriver", "pry"], "secs": 6.0, "get": {"plank": 3, "electronics": 2, "wire": 1, "rubber": 2}, "skill": "engineering", "noise": 10.0, "heavy": 3},
	"tool_rack": {"name": "Tool Rack", "tools": ["screwdriver", "pry", "hammer"], "secs": 4.0, "get": {"plank": 2, "screws": 4, "scrap_metal": 1}, "skill": "carpentry", "noise": 8.0, "heavy": 2},
	"workbench": {"name": "Workbench", "tools": ["saw", "pry"], "secs": 7.0, "get": {"plank": 6, "nails": 8, "scrap_metal": 1}, "skill": "carpentry", "noise": 11.0, "heavy": 3},
	"mailbox": {"name": "Letterbox", "tools": ["wrench", "pry", "axe"], "secs": 3.0, "get": {"sheet_metal": 1, "plank": 1, "screws": 2}, "skill": "engineering", "noise": 9.0, "heavy": 1},
	"pallet": {"name": "Pallet", "tools": ["pry", "hammer"], "secs": 3.0, "get": {"plank": 4, "nails": 6}, "skill": "carpentry", "noise": 10.0, "heavy": 2},
	"tire_pile": {"name": "Stack of Tyres", "tools": ["knife"], "secs": 5.0, "get": {"rubber": 6}, "skill": "engineering", "noise": 4.0, "heavy": 3},
	"cardboard_boxes": {"name": "Cardboard Boxes", "tools": [], "secs": 1.6, "get": {"leaves": 3}, "skill": "scavenging", "noise": 3.0, "heavy": 1},
	"barrel": {"name": "Barrel", "tools": ["wrench", "demolish"], "secs": 4.0, "get": {"sheet_metal": 2}, "skill": "engineering", "noise": 15.0, "heavy": 2},
	"road_barrier": {"name": "Road Barrier", "tools": ["wrench"], "secs": 4.0, "get": {"plastic": 3, "scrap_metal": 1}, "skill": "engineering", "noise": 9.0, "heavy": 2},
	"traffic_cone": {"name": "Traffic Cone", "tools": ["knife"], "secs": 1.5, "get": {"plastic": 1}, "skill": "scavenging", "noise": 2.0, "heavy": 1},
	"fence_wood": {"name": "Fence", "tools": ["pry", "axe", "saw", "hammer"], "secs": 3.5, "get": {"plank": 3, "nails": 4}, "skill": "carpentry", "noise": 13.0, "heavy": 0},
	"gun_locker": {"name": "Gun Locker", "tools": ["wrench"], "secs": 8.0, "get": {"sheet_metal": 4, "screws": 6}, "skill": "engineering", "noise": 14.0, "heavy": 3},
	"wood_crate_storage": {"name": "Wooden Crate", "tools": ["pry", "hammer"], "secs": 3.5, "get": {"plank": 4, "nails": 6}, "skill": "carpentry", "noise": 10.0, "heavy": 2},
}

const TOOL_NAMES := {"knife": "knife", "saw": "saw", "pry": "crowbar", "hammer": "hammer", "axe": "axe", "screwdriver": "screwdriver", "wrench": "wrench", "demolish": "sledgehammer"}

## what turns up in the dust: [item, count, weight]
const SOFA := [["battery", 1, 5], ["lighter", 1, 2], ["screws", 2, 4], ["chips", 1, 2], ["cloth", 1, 4], ["car_keys", 1, 1], ["painkillers", 1, 1], ["", 0, 9]]
const UNDER_BED := [["duffel", 1, 1], ["sneakers", 1, 3], ["bat", 1, 2], ["flashlight", 1, 2], ["ammo_9mm", 6, 1], ["cloth", 2, 4], ["book_firstaid", 1, 1], ["jar", 1, 2], ["", 0, 11]]
const RUBBISH := [["empty_bottle", 2, 8], ["scrap_metal", 1, 5], ["plastic", 1, 6], ["rotten_food", 1, 6], ["cloth", 1, 4], ["glass", 1, 3], ["wire", 1, 2], ["battery", 1, 2], ["canned_beans", 1, 1], ["", 0, 5]]

## the post. {who, body, does?}: "key" opens that house, "money" and the rest is only people
const LETTERS := [
	{"who": "Final notice — Valley Water & Power", "body": "Your account is 60 days overdue. If payment is not received by the 14th we will be forced to disconnect your supply.\n\nSomeone has written across it in red pen:\n\nJOKE'S ON YOU, FRANK."},
	{"who": "A note, folded twice", "body": "Danny —\n\nGone to get your nan. Back door sticks, so use the front. Spare key is under the third brick from the drain, same as always.\n\nIf we're not here by dark don't come looking. Lock it. I mean it.\n\nMum x", "does": "key"},
	{"who": "Child's drawing", "body": "Four people holding hands in front of a house with a very large sun. One of them is coloured in grey.\n\nOn the back, in an adult's hand: \"She drew this on Tuesday. She keeps asking when he's coming downstairs.\""},
	{"who": "Harlan County Health Dept.", "body": "FREE FLU CLINIC — SATURDAY\n\nResidents with fever, grey discolouration at the fingertips or loss of appetite should attend the clinic on Main Street. Please bring one form of ID.\n\nDo NOT attend if you have been bitten. Call the number below.\n\nThe number has been scratched out."},
	{"who": "Letter, never collected", "body": "Hey stranger. It's been three weeks and you haven't written so I'm assuming you met someone or you died, ha.\n\nIt's gotten weird here in the city. They shut the bridges. Dad says it'll blow over. I'm coming up to yours anyway, I'll be on the Thursday bus. Leave a light on?\n\n— Jo"},
	{"who": "Seed catalogue, spring edition", "body": "Page 14 is folded down. Somebody has circled pumpkins, potatoes and a \"no-dig carrot mix\", and written next to it:\n\n\"Potatoes. If it all goes wrong you want potatoes.\"\n\nA paper packet is taped inside the cover.", "does": "seeds"},
	{"who": "Neighbourhood Watch", "body": "To whoever keeps letting their dog bark after 10pm:\n\nWe all heard it. And then on Sunday we all heard it stop.\n\nPlease check on the Millers at number 9. Nobody else will."},
	{"who": "A note, taped to the inside of the lid", "body": "HOUSE IS EMPTY. Took everything. Don't break the windows, they come to the noise.\n\nKey's in the gutter by the door if you need a roof. Good luck to you.\n\n— R. & M.", "does": "key"},
	{"who": "Postcard — a lighthouse", "body": "Wish you were here! Weather lovely, no news on the telly at all which is the whole point. Back on the 3rd.\n\nThe postmark is four days after the bridges closed."},
	{"who": "Pay slip — Valley Hardware", "body": "Hours: 61. Overtime: 21.\n\nNote from the manager: \"Thanks for staying on. We sold every sheet of ply in the building. I put a few things by for you in the back, behind the paint. Don't tell Greg.\""},
	{"who": "Letter from a bank", "body": "Dear valued customer, due to circumstances beyond our control all branches are closed until further notice. Your money is safe.\n\nIt is the last word that somebody has underlined, three times."},
	{"who": "Handwritten, shaking", "body": "I put her in the wardrobe and I turned the key. She's still knocking. It's been two days. She was always so patient.\n\nIf you go in there please be kind and be quick.\n\nI'm sorry. I couldn't."},
	{"who": "Church newsletter", "body": "This Sunday's bake sale is CANCELLED.\nThis Sunday's service is CANCELLED.\n\nFather Doyle will be at the church with the doors open for as long as he is able. Bring blankets. Bring tins. Bring anyone."},
	{"who": "Engineer's card — Valley Water & Power", "body": "Sorry we missed you!\n\nThe card is for a meter reading. On the back: \"Reservoir pumps are on the same line as the town. When the power goes you'll have what's in the pipes and the tanks, that's it. FILL YOUR BATH. Tell people.\""},
	{"who": "Birthday card", "body": "HAPPY 7TH BIRTHDAY OLLIE!\n\nThere's a five in there for you, don't let your brother see. We'll do it properly when they open the roads. Grandad's already bought the bike, act surprised.", "does": "battery"},
	{"who": "Letter, wet through", "body": "…don't use the generator after dark, they hear it from the ridge…\n\n…boil it, even if it looks clean…\n\n…and if one of them howls, move. Doesn't matter where. Just don't be there when the rest arrive."},
]

## what is on. Channel -> day -> lines. The last entry of a channel is repeated until the power goes.
const CHANNELS := [
	{"name": "Channel 8 — News", "days": [
		["This is Channel 8. It's three weeks today. There are four of us left in the building.", "It's the noise that brings them. Car alarms, dogs, gunshots. If you have to break a window, don't stay to look at it.", "They're slow until they've seen you. Then some of them aren't.", "The power people have told us the grid is running with nobody at the desk. It could be days. It could be tonight. Fill anything that holds water."],
		["We're going to leave this camera on and go up to the roof.", "If you can hear us: the head. It's the only thing that keeps them down.", "Burn them if you can. They come apart, but it takes weeks, and the smell brings others.", "My name's Alice Merrin. I read the news here for eleven years. Good luck, everybody."],
		["An empty studio. Then the tape starts over, from the first week.", "\"…officials are calling it a seasonal illness and say there is no cause for alarm.\"", "\"In sport, Saturday's fixture has been postponed for the third week running.\"", "\"And finally: the hospital has thanked the public for its patience, and asks that you please stop bringing people in.\""],
		["An empty studio. Someone has written NOBODY IS COMING on the weather map, and under it, in different handwriting, SO WE GO TO THEM.", "The chair turns a little, as if somebody just got up."]]},
	{"name": "Channel 3 — At Home with Marjorie", "skill": true, "days": [
		["Hello my loves. Today: getting more out of a tin. Drain the beans, keep the water, that's your soup.", "Never pull a nail when you can lever it. Bar under the head, block under the bar, and lean. See? Straight enough to use twice."],
		["(A repeat.) Hello my loves. A few of you have rung in about boards for the windows, so let's do it properly.", "Two planks crossed hold better than three side by side. Nail into the frame, not the plaster. That's it. Good and ugly."],
		["Hello my loves. I'm doing this one from my own kitchen, so mind the mess.", "A cut wants washing before it wants wrapping. Clean water, then the sharp stuff, then the bandage. Change it every day or it'll turn on you."],
		["Hello my loves. No callers today. That's all right.", "Potatoes. Cut so each piece has an eye, let them dry a day, a hand deep in the earth. You'll be glad of them by summer. Somebody will."],
		["A test card. Marjorie's kettle is still on the ring behind it, and somebody has turned it off."]]},
	{"name": "Channel 12 — Public Information", "days": [
		["THIS IS A MESSAGE FROM THE EMERGENCY AUTHORITY. Stay in your home. Lock your doors. Help is on its way."],
		["THIS IS A MESSAGE FROM THE EMERGENCY AUTHORITY. Do not approach the sick, even if they are known to you."],
		["THIS IS A MESSAGE FROM THE EMERGENCY AUTHORITY. Make for high ground. Do not use the bridges. The bridges have been removed."],
		["THIS IS A MESSAGE FROM THE EMERGENCY AUTHORITY. This is a recorded message. This is a recorded message. This is a"]]},
	{"name": "Channel 5", "days": [
		["Static. If you watch it for long enough it starts to look like snow coming down on the valley."]]},
]
## what Marjorie teaches, by day
const LESSONS := [["carpentry", 12.0], ["carpentry", 18.0], ["firstaid", 18.0], ["farming", 18.0]]

const KNOCK_DEAD := ["Something bangs back.", "A slow scrape, on the other side. Then a thump.", "Whatever is in there has heard you."]
const KNOCK_EMPTY := ["No answer.", "Nothing. Just the house settling.", "Quiet. That could mean anything."]
