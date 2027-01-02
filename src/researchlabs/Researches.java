package researchlabs;

import arc.*;
import arc.files.*;
import arc.graphics.g2d.*;
import arc.scene.style.*;
import arc.struct.*;
import arc.util.*;
import arc.util.serialization.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.content.TechTree.*;
import mindustry.ctype.*;
import mindustry.game.Objectives;
import mindustry.gen.*;
import mindustry.mod.Mods.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.storage.*;
import mindustry.world.meta.*;

/** Registry of all researches: the JSON ones plus the generated ones. */
public class Researches{
    public static final Seq<Research> all = new Seq<>();
    public static final ObjectMap<String, Research> byId = new ObjectMap<>();
    /** content -> researches that unlock it */
    public static final ObjectMap<UnlockableContent, Seq<Research>> owners = new ObjectMap<>();
    /** MultiCrafter recipes and the block that has them. Recipes are not in the game's content list. */
    public static final OrderedMap<UnlockableContent, Block> recipes = new OrderedMap<>();
    public static final Seq<String> errors = new Seq<>();

    public static void load(){
        all.clear(); byId.clear(); owners.clear(); recipes.clear(); errors.clear();
        findRecipes();
        for(LoadedMod mod : Vars.mods.orderedMods()){
            if(!mod.enabled() || mod.root == null) continue;
            Fi dir = mod.root.child("research");
            if(!dir.exists()) continue;
            dir.walk(file -> {
                if(!file.extEquals("json") && !file.extEquals("hjson")) return;
                try{
                    read(mod.name, file);
                }catch(Exception e){
                    error(mod.name + "/research/" + file.name() + ": " + Strings.getSimpleMessage(e));
                }
            });
        }
        generate();
        link();
        dropDeadlocks();
        Log.info("[research-labs] @ researches loaded, @ recipes, @ errors.", all.size, recipes.size, errors.size);
    }

    /**
     * The tech tree may ask to produce something first that only this research, or one
     * after it, unlocks. Nobody could ever meet that, so such requirements are dropped.
     */
    static void dropDeadlocks(){
        for(Research r : all){
            if(r.auto || r.objectives.isEmpty()) continue;
            ObjectSet<UnlockableContent> behind = new ObjectSet<>();
            collectUnlocks(r, behind, new ObjectSet<>());
            r.objectives.removeAll(o ->
                (o instanceof Objectives.Produce p && behind.contains(p.content))
                || (o instanceof Objectives.Research q && behind.contains(q.content)));
        }
    }

    static void collectUnlocks(Research r, ObjectSet<UnlockableContent> out, ObjectSet<Research> seen){
        if(!seen.add(r)) return;
        for(UnlockableContent c : r.unlocks) out.add(c);
        for(Research child : r.children) collectUnlocks(child, out, seen);
    }

    static void error(String message){
        errors.add(message);
        Log.warn("[research-labs] @", message);
    }

    static void findRecipes(){
        for(Block block : Vars.content.blocks()){
            try{
                var field = block.getClass().getField("recipes");
                Object value = field.get(block);
                if(value instanceof Seq<?> seq){
                    for(Object o : seq){
                        if(o instanceof UnlockableContent u) recipes.put(u, block);
                    }
                }
            }catch(NoSuchFieldException ignored){
                //not a multicrafter
            }catch(Exception e){
                error("Cannot read recipes of " + block.name + ": " + e);
            }
        }
    }

    static void read(String mod, Fi file){
        Jval root = Jval.read(file.readString("UTF-8"));
        if(root.isArray()){
            int i = 0;
            for(Jval value : root.asArray()) add(mod, file.nameWithoutExtension() + "-" + (i++), value);
        }else{
            add(mod, file.nameWithoutExtension(), root);
        }
    }

    static void add(String mod, String fallbackName, Jval json){
        String name = json.getString("name", fallbackName);
        Research r = new Research(mod + "-" + name);
        r.title = Core.bundle.get("research." + r.id + ".name", json.getString("title", name));
        r.description = Core.bundle.get("research." + r.id + ".description", json.getString("description", null));
        r.iconName = json.getString("icon", null);
        if(r.iconName != null && Core.atlas != null && Core.atlas.has(mod + "-" + r.iconName)) r.iconName = mod + "-" + r.iconName;
        r.tree = json.getString("tree", "bundles");
        r.tier = json.getInt("tier", 1);

        for(String ref : strings(json, "unlocks")){
            UnlockableContent c = find(ref, mod);
            if(c == null) error(r.id + ": unknown content '" + ref + "'");
            else if(!c.alwaysUnlocked) r.unlocks.addUnique(c);
        }
        r.repeatable = json.getBool("infinite", json.has("levels") || json.has("costScale"));
        r.levels = json.getInt("levels", 0);
        r.costScale = json.has("costScale") ? json.get("costScale").asFloat() : 1.5f;
        if(r.costScale <= 0f){
            error(r.id + ": costScale must be above 0");
            r.costScale = 1f;
        }
        if(json.has("boosts")) readBoosts(r, mod, json.get("boosts"));
        if(!json.has("unlocks") && !json.has("boosts")) error(r.id + ": needs an 'unlocks' or 'boosts' list");
        if(!json.has("tree") && r.unlocks.isEmpty() && r.boosts.any()) r.tree = "boosts";

        r.parentRefs.addAll(strings(json, json.has("parent") ? "parent" : "parents"));

        if(json.has("cost")){
            Seq<ItemStack> stacks = new Seq<>();
            Seq<Float> each = new Seq<>();
            for(String entry : strings(json, "cost")){
                String[] split = entry.split("/");
                UnlockableContent c = find("item:" + split[0].trim(), mod);
                if(c instanceof Item item && (split.length == 2 || split.length == 3)){
                    stacks.add(new ItemStack(item, Strings.parseInt(split[1].trim(), 1)));
                    each.add(split.length == 3 ? Strings.parseFloat(split[2].trim(), -1f) : -1f);
                }else error(r.id + ": bad cost '" + entry + "', expected item/amount or item/amount/seconds");
            }
            r.cost = stacks.toArray(ItemStack.class);
            float itemTime = json.has("itemTime") ? json.get("itemTime").asFloat() : secondsPerItem;
            if(json.has("itemTime") || each.contains(f -> f >= 0f)){
                float sum = 0f;
                for(int i = 0; i < r.cost.length; i++) sum += r.cost[i].amount * (each.get(i) >= 0f ? each.get(i) : itemTime);
                r.time = sum;
            }else{
                r.time = defaultTime(r.cost);
            }
        }else{
            r.cost = defaultCost(r.unlocks);
            r.time = json.has("itemTime") ? json.get("itemTime").asFloat() * total(r.cost) : defaultTime(r.cost);
        }
        if(json.has("time")) r.time = json.get("time").asFloat();

        for(UnlockableContent c : r.unlocks){
            if(c.techNode != null) r.objectives.addAll(c.techNode.objectives);
        }

        if(byId.containsKey(r.id)){
            error("Duplicate research id " + r.id);
            return;
        }
        register(r);
    }

    /** Accepts "x": "a", "x": ["a", "b"] */
    static Seq<String> strings(Jval json, String key){
        Seq<String> out = new Seq<>();
        Jval value = json.get(key);
        if(value == null) return out;
        if(value.isArray()){
            for(Jval v : value.asArray()) out.add(v.asString());
        }else{
            out.add(value.asString());
        }
        return out;
    }

    static void register(Research r){
        all.add(r);
        byId.put(r.id, r);
        for(UnlockableContent c : r.unlocks) owners.get(c, Seq::new).add(r);
    }

    /** "duo", "item:titanium", "unit:flare", "recipe:name", "blockname/recipename" */
    public static @Nullable UnlockableContent find(String ref, String mod){
        String type = null;
        int colon = ref.indexOf(':');
        if(colon > 0){
            type = ref.substring(0, colon);
            ref = ref.substring(colon + 1);
        }

        int slash = ref.indexOf('/');
        if(slash > 0){
            String block = ref.substring(0, slash), recipe = ref.substring(slash + 1);
            for(var entry : recipes){
                Block b = entry.value;
                if((b.name.equals(block) || b.name.equals(mod + "-" + block)) && (entry.key.name.equals(recipe) || entry.key.name.endsWith("-" + recipe))) return entry.key;
            }
            return null;
        }

        for(String name : new String[]{ref, mod + "-" + ref}){
            if(type == null || type.equals("recipe")){
                for(UnlockableContent u : recipes.orderedKeys()){
                    if(type != null && u.name.equals(name)) return u;
                }
            }
            ContentType[] types = {ContentType.block, ContentType.unit, ContentType.item, ContentType.liquid, ContentType.sector, ContentType.planet, ContentType.status, ContentType.weather};
            for(ContentType t : types){
                if(type != null && !t.name().equals(type)) continue;
                for(Content c : Vars.content.getBy(t)){
                    if(c instanceof UnlockableContent u && u.name.equals(name)) return u;
                }
            }
            if(type == null){
                for(UnlockableContent u : recipes.orderedKeys()){
                    if(u.name.equals(name)) return u;
                }
            }
        }
        return null;
    }

    static ItemStack[] defaultCost(Seq<UnlockableContent> contents){
        ObjectIntMap<Item> sum = new ObjectIntMap<>();
        Seq<Item> order = new Seq<>();
        for(UnlockableContent c : contents){
            ItemStack[] req = c.techNode != null ? c.techNode.requirements : c.researchRequirements();
            for(ItemStack s : req){
                //never ask for an item that this research is what unlocks
                if(s.amount <= 0 || contents.contains(s.item)) continue;
                order.addUnique(s.item);
                sum.increment(s.item, 0, s.amount);
            }
        }
        return order.map(i -> new ItemStack(i, sum.get(i))).toArray(ItemStack.class);
    }

    static float defaultTime(ItemStack[] cost){
        float total = total(cost);
        return total <= 0 ? 20f : total * secondsPerItem;
    }

    /** Lab seconds one item takes to turn into research. */
    public static final float secondsPerItem = 0.2f;

    public static int total(ItemStack[] cost){
        int total = 0;
        for(ItemStack s : cost) total += s.amount;
        return total;
    }

    static final Seq<String> boostTypes = Seq.with("drillSpeed", "drillOutput", "craftSpeed", "unitSpeed", "labSpeed");

    static void readBoosts(Research r, String mod, Jval list){
        for(Jval json : list.isArray() ? list.asArray() : Seq.with(list)){
            Research.Boost boost = new Research.Boost();
            boost.type = json.getString("type", "");
            boost.amount = json.has("amount") ? json.get("amount").asFloat() : 0f;
            if(!boostTypes.contains(boost.type) || boost.amount <= 0f){
                error(r.id + ": bad boost, type must be one of " + boostTypes + " with a positive amount");
                continue;
            }
            for(String ref : strings(json, "blocks")){
                if(find("block:" + ref, mod) instanceof Block b) boost.blocks.add(b);
                else error(r.id + ": unknown block '" + ref + "' in boost");
            }
            //a boost that named blocks must not turn into "all blocks" because of a typo
            if(json.has("blocks") && boost.blocks.isEmpty()) continue;
            r.boosts.add(boost);
        }
    }

    /** Whether a content gets its own automatic research when no JSON research unlocks it. */
    static boolean wantsAuto(UnlockableContent c){
        if(c.alwaysUnlocked) return false;
        if(c instanceof Block b){
            BuildVisibility v = b.buildVisibility;
            if(v == BuildVisibility.hidden || v == BuildVisibility.debugOnly || v == BuildVisibility.sandboxOnly
                || v == BuildVisibility.editorOnly || v == BuildVisibility.worldProcessorOnly) return false;
            return b.requirements.length > 0 || b.techNode != null;
        }
        if(c instanceof UnitType u){
            if(u.hidden || u.internal) return false;
            //core units come with their core
            return !Vars.content.blocks().contains(b -> b instanceof CoreBlock core && core.unitType == u);
        }
        if(c instanceof Item || c instanceof Liquid) return !c.isHidden();
        if(c instanceof SectorPreset) return c.techNode != null;
        return recipes.containsKey(c);
    }

    static String treeOf(UnlockableContent c){
        if(c instanceof Block) return "buildings";
        if(c instanceof UnitType) return "units";
        if(c instanceof Item || c instanceof Liquid) return "items";
        if(c instanceof SectorPreset) return "sectors";
        return "recipes";
    }

    static void generate(){
        Seq<UnlockableContent> candidates = new Seq<>();
        candidates.addAll(Vars.content.blocks()).addAll(Vars.content.units()).addAll(Vars.content.items())
            .addAll(Vars.content.liquids()).addAll(Vars.content.sectors()).addAll(recipes.orderedKeys());
        for(UnlockableContent c : candidates){
            if(owners.containsKey(c) || !wantsAuto(c)) continue;
            Research r = new Research("auto:" + treeOf(c) + ":" + c.name);
            r.auto = true;
            r.title = c.localizedName;
            r.description = c.description;
            r.tree = treeOf(c);
            r.unlocks.add(c);
            r.cost = defaultCost(r.unlocks);
            r.time = defaultTime(r.cost);
            if(c.techNode != null) r.objectives.addAll(c.techNode.objectives);
            register(r);
        }
    }

    static void link(){
        for(Research r : all){
            if(!r.parentRefs.isEmpty()){
                for(String ref : r.parentRefs){
                    Research p = byId.get(ref);
                    String mod = r.id.substring(0, Math.max(0, r.id.lastIndexOf('-')));
                    if(p == null) p = all.find(other -> !other.auto && other.id.endsWith("-" + ref));
                    if(p == null){
                        UnlockableContent c = find(ref, mod);
                        if(c != null && owners.containsKey(c)) p = owners.get(c).first();
                        else if(c != null && c.alwaysUnlocked) continue;
                    }
                    if(p == null) error(r.id + ": unknown parent '" + ref + "'");
                    else addParent(r, p);
                }
            }else if(r.auto){
                UnlockableContent c = r.unlocks.first();
                TechNode node = c.techNode == null ? null : c.techNode.parent;
                //recipes without their own tech node hang below their block
                if(node == null && recipes.containsKey(c)){
                    Seq<Research> block = owners.get(recipes.get(c));
                    if(block != null) addParent(r, block.first());
                }
                //walk up past nodes that nothing researches (always unlocked content)
                while(node != null){
                    Seq<Research> found = owners.get(node.content);
                    if(found != null){
                        addParent(r, found.first());
                        break;
                    }
                    node = node.parent;
                }
            }
        }
    }

    /** Adds a requirement, refusing loops that would make researches impossible. */
    static void addParent(Research child, Research parent){
        if(child == parent) return;
        if(reaches(parent, child, new ObjectSet<>())){
            if(!child.auto) error(child.id + ": parent " + parent.id + " would create a loop, ignored");
            return;
        }
        if(child.parents.addUnique(parent)) parent.children.add(child);
    }

    static boolean reaches(Research from, Research target, ObjectSet<Research> seen){
        if(from == target) return true;
        if(!seen.add(from)) return false;
        return from.parents.contains(p -> reaches(p, target, seen));
    }

    public static Drawable icon(Research r){
        if(r.iconName != null){
            UnlockableContent c = find(r.iconName, "research-labs");
            if(c != null) return new TextureRegionDrawable(iconOf(c));
            if(Core.atlas.has(r.iconName)) return new TextureRegionDrawable(Core.atlas.find(r.iconName));
            if(Icon.icons.containsKey(r.iconName)) return Icon.icons.get(r.iconName);
        }
        if(r.unlocks.isEmpty() && r.boosts.any()){
            var blocks = r.boosts.first().blocks;
            return blocks.isEmpty() ? Icon.up : new TextureRegionDrawable(iconOf(blocks.iterator().next()));
        }
        return r.unlocks.isEmpty() ? Icon.tree : new TextureRegionDrawable(iconOf(r.unlocks.first()));
    }

    public static TextureRegion iconOf(UnlockableContent c){
        if(c.uiIcon != null && c.uiIcon.found()) return c.uiIcon;
        //recipes have no icon of their own: show the first thing they make
        Block owner = recipes.get(c);
        if(owner != null){
            try{
                Object output = c.getClass().getField("output").get(c);
                ItemStack[] items = (ItemStack[])output.getClass().getMethod("getItems").invoke(output);
                if(items.length > 0) return items[0].item.uiIcon;
                LiquidStack[] liquids = (LiquidStack[])output.getClass().getMethod("getLiquids").invoke(output);
                if(liquids.length > 0) return liquids[0].liquid.uiIcon;
            }catch(Exception ignored){}
            return owner.uiIcon;
        }
        return Core.atlas.find("error");
    }
}
