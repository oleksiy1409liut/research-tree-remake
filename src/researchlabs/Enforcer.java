package researchlabs;

import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.payloads.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.units.*;

import static mindustry.Vars.*;

/**
 * Makes locks real in custom games, where the game itself treats everything as unlocked.
 * Blocks go into the map's banned list. Units, items, liquids and recipes are blocked
 * by switching off the player's buildings that would make them.
 * In campaign the game does this itself through the unlock flags.
 */
public class Enforcer{
    static final String bannedTag = "rlabs-banned", offTag = "rlabs-off";

    static void reset(){}

    static boolean locked(@Nullable UnlockableContent c){
        return c != null && !c.alwaysUnlocked && ResearchState.mode() == ResearchState.Mode.custom
            && Researches.owners.containsKey(c) && !ResearchState.unlocked(c);
    }

    public static void apply(){
        applyBans();
        applyBuildings();
    }

    static void applyBans(){
        ObjectSet<Block> ours = new ObjectSet<>();
        for(String name : state.rules.tags.get(bannedTag, "").split(",")){
            Block b = name.isEmpty() ? null : content.block(name);
            if(b != null) ours.add(b);
        }
        boolean changed = false;
        for(Block b : content.blocks()){
            boolean want = locked(b);
            if(want && !ours.contains(b) && !state.rules.isBanned(b)){
                setBanned(b, true);
                ours.add(b);
                changed = true;
            }else if(!want && ours.contains(b)){
                setBanned(b, false);
                ours.remove(b);
                changed = true;
            }
        }
        if(changed){
            state.rules.tags.put(bannedTag, ours.toSeq().map(b -> b.name).toString(","));
            if(net.server()) Call.setRules(state.rules);
            if(!headless && ui != null) ui.hudfrag.blockfrag.rebuild();
        }
    }

    static void setBanned(Block b, boolean banned){
        if(banned != state.rules.blockWhitelist) state.rules.bannedBlocks.add(b);
        else state.rules.bannedBlocks.remove(b);
    }

    static void applyBuildings(){
        IntSet off = new IntSet();
        for(String s : state.rules.tags.get(offTag, "").split(",")){
            if(!s.isEmpty()) off.add(Strings.parseInt(s, -1));
        }
        IntSeq next = new IntSeq();
        for(Building build : Groups.build){
            if(build.team != state.rules.defaultTeam) continue;
            if(blocked(build)){
                build.enabled = false;
                next.add(build.pos());
            }else if(off.contains(build.pos())){
                build.enabled = true;
            }
        }
        StringBuilder out = new StringBuilder();
        for(int i = 0; i < next.size; i++) out.append(next.get(i)).append(',');
        if(out.length() == 0) state.rules.tags.remove(offTag);
        else state.rules.tags.put(offTag, out.toString());
    }

    static boolean blocked(Building build){
        if(ResearchState.mode() != ResearchState.Mode.custom) return false;
        Block block = build.block;

        if(build instanceof Drill.DrillBuild d && locked(d.dominantItem)) return true;
        if(build instanceof BeamDrill.BeamDrillBuild d && locked(d.lastItem)) return true;
        if(build instanceof Pump.PumpBuild p && locked(p.liquidDrop)) return true;
        if(block instanceof SolidPump p && locked(p.result)) return true;
        if(block instanceof WallCrafter w && locked(w.output)) return true;
        if(block instanceof Separator s && s.results != null){
            for(ItemStack stack : s.results) if(locked(stack.item)) return true;
        }
        if(block instanceof GenericCrafter c){
            if(c.outputItems != null) for(ItemStack stack : c.outputItems) if(locked(stack.item)) return true;
            if(c.outputLiquids != null) for(LiquidStack stack : c.outputLiquids) if(locked(stack.liquid)) return true;
        }
        if(build instanceof UnitFactory.UnitFactoryBuild f && block instanceof UnitFactory factory){
            if(f.currentPlan >= 0 && f.currentPlan < factory.plans.size && locked(factory.plans.get(f.currentPlan).unit)) return true;
        }
        if(build instanceof Reconstructor.ReconstructorBuild r && r.payload != null){
            Object payload = r.payload;
            if(payload instanceof UnitPayload up && locked(r.upgrade(up.unit.type))) return true;
        }
        if(build instanceof UnitAssembler.UnitAssemblerBuild a && locked(a.plan().unit)) return true;

        return recipeBlocked(build);
    }

    /** MultiCrafter support, through reflection so the library stays optional. */
    static boolean recipeBlocked(Building build){
        if(!Researches.recipes.containsValue(build.block, true)) return false;
        try{
            Object current = build.getClass().getField("currentRecipe").get(build);
            if(!(current instanceof UnlockableContent recipe)) return false;
            boolean bad = locked(recipe);
            if(!bad && current instanceof UnlockableContent u){
                //locked items made by an allowed recipe
                Object output = u.getClass().getField("output").get(u);
                for(ItemStack s : (ItemStack[])output.getClass().getMethod("getItems").invoke(output)) if(locked(s.item)) return true;
                for(LiquidStack s : (LiquidStack[])output.getClass().getMethod("getLiquids").invoke(output)) if(locked(s.liquid)) return true;
            }
            if(!bad) return false;

            //switch to an allowed recipe when there is one
            if(!build.block.getClass().getField("autoSelectRecipe").getBoolean(build.block)){
                Seq<?> list = (Seq<?>)build.block.getClass().getField("recipes").get(build.block);
                for(int i = 0; i < list.size; i++){
                    if(list.get(i) instanceof UnlockableContent u && !locked(u)){
                        build.configureAny(i);
                        return false;
                    }
                }
            }
            return true;
        }catch(Exception e){
            Log.debug("[research-labs] recipe check failed: @", e);
            return false;
        }
    }
}
