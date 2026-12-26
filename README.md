# Research Labs (Mindustry v159)

Put `ResearchLabs.jar` in your mods folder. Build a **Research Lab** (Beryllium Lab on Erekir),
tap it, press the tree button, pick a research, press **Research here**.
Labs take items from conveyors and from the core. Several labs on one research work faster.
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

Content not listed in any JSON research gets its own automatic research following the vanilla tree.
Cost and time are multiplied by the cost setting (25% custom, 50% campaign by default).

## JSON labs
A normal block file in `content/blocks/` with `type: ResearchLab`.
Extra fields: `tier`, `speed`, `itemRate`, `useCore`, `trees` (limits which tabs it can research:
buildings, units, items, recipes, bundles, sectors, or your own).
Add `dependencies: ["research-labs"]` to your mod.hjson. See the example mod.

## MultiCrafter
Recipes of JojoFR1's MultiCrafter get their own researches. Tested with MultiCrafter 1.5.2
(1.5.3 and later need a newer game build than 159).
