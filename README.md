# Research Labs (Mindustry v160)

Version 1.4.1. Download [`releases/ResearchLabs-1.4.1.jar`](releases/ResearchLabs-1.4.1.jar) and put it in your mods folder
(desktop only). To build it yourself: `./build.sh /path/to/Mindustry.jar`.

**The labs and the sample researches are in the
[example mod](https://github.com/oleksiy1409liut/research-remake-example)** (it also needs MultiCrafter).
Install it, or any mod that adds a lab with `alwaysUnlocked: true`. Without one, Research Labs stays
inactive and locks nothing.

Build a **Research Lab** (Beryllium Lab on Erekir),
tap it, press the tree button, pick a research, press **Research here**.
Labs take items from conveyors and from the core. All item types are used up side by side, and a
missing type stalls the research. Every lab on the same research adds its speed, so the timer drops.
The refresh button on a lab makes it pick the cheapest available research by itself.

## Custom games
Everything without `alwaysUnlocked` starts locked. Progress is saved with the game and shared with
multiplayer clients. Inactive in sandbox, editor and PvP. To switch it off: Settings > Research Labs,
or set the map rule tag `researchLabs` to `off`.
Locked blocks cannot be built. Locked items, liquids, units and recipes stop the building that makes them.
An item must be researched before it can be used to pay for another research.

## Campaign
Labs work alongside the normal tech tree. "Disable vanilla research" (main menu, in the Research Labs
screen or settings) switches to lab-only progress. Your normal unlocks are saved in
`<game data>/research-labs/vanilla-research.txt` and come back when you restore them.
**Restore before removing or disabling the mod.**

## JSON researches
Files in `research/` of any mod (one object, or an array):

    name: air-force
    title: Air Force
    description: Shown in the tree.
    icon: air-badge          # your sprite, a content name, or a game icon name
    tree: army               # tab name, default "bundles"
    unlocks: ["air-factory", "unit:flare", "item:titanium", "liquid:cryofluid", "myblock/myrecipe"]
    parents: ["basic-drilling"]   # research names or content names
    cost: ["copper/300", "lead/200"]   # optional
    time: 60                 # seconds at lab speed 1, optional
    tier: 1                  # minimum lab tier
    itemTime: 0.5            # lab seconds per item, used when "time" is not set (default 0.2)

A cost can set its own seconds per item: `"silicon/75/1"`. `time` overrides both.
Inside `{ }` or `[ ]`, put text containing a comma in quotes.

## Boosts
    name: fast-drills
    title: Fast Drills
    boosts: [
      {type: "drillSpeed", amount: 0.25}
      {type: "drillOutput", amount: 1, blocks: ["mechanical-drill"]}
    ]
    cost: ["copper/200", "lead/100"]

Types: `drillSpeed`, `drillOutput` (extra items per cycle), `craftSpeed` (factories, including
MultiCrafter), `unitSpeed`, `labSpeed`. Speed amounts are fractions (0.25 = +25%). `blocks` is
optional; without it the boost applies to every building of that kind. Boosts add up.

Content not listed in any JSON research gets its own automatic research following the vanilla tree.
Cost and time are multiplied by the cost setting (25% custom, 50% campaign by default).

## JSON labs
A normal block file in `content/blocks/` with `type: ResearchLab`.
Extra fields: `tier`, `speed`, `itemRate`, `useCore`, `trees` (limits which tabs it can research:
buildings, units, items, recipes, bundles, sectors, or your own).
Add `dependencies: ["research-labs"]` to your mod.hjson. 

## Repeatable researches
Add `infinite: true` to research something again and again. Boosts add up with every level.

    infinite: true
    levels: 10        # optional limit; leave out (or 0) for no limit
    costScale: 1.5    # cost and time multiplier per level, default 1.5 (1 = same price every time)

Setting `levels` or `costScale` alone also makes a research repeatable. Researches that require a
repeatable one only need its first level. A lab keeps going to the next level by itself.

## MultiCrafter
Recipes of JojoFR1's MultiCrafter get their own researches. MultiCrafter is optional.

## Fixed in 1.4.1
- Campaign: a research no longer asks you to produce something that only it (or a later research) unlocks.

## Changes in 1.4
- The Research, Beryllium and Advanced Labs and the built-in researches moved to the example mod.
- Fixed: a JSON lab without `trees` failed to load.
- Labs already placed in saves are kept once the example mod is installed. Progress on the moved
  researches starts over, since their IDs changed.

## Changes since 1.1
- Research boosts: drill speed, items per drill cycle, factory speed, unit build speed, lab speed.
- Repeatable researches with an optional level limit and a cost multiplier.
- All cost items are consumed side by side; the timer counts seconds per item and drops with more labs.
- Three boost researches (now in the example mod).
