package researchlabs;

import arc.struct.*;
import arc.util.*;
import mindustry.gen.*;
import mindustry.type.*;
import mindustry.world.*;
import mindustry.world.blocks.production.*;
import mindustry.world.blocks.units.*;

import static mindustry.Vars.*;

/**
 * Applies researched bonuses. Instead of replacing any blocks, it watches how far each building
 * got since the last tick and adds a share on top, so modded blocks and overdrive keep working.
 */
public class Boosts{
    private static final Seq<Research.Boost> active = new Seq<>();
    private static final IntFloatMap last = new IntFloatMap(), owed = new IntFloatMap();
    private static float timer = 100f;

    static void reset(){
        active.clear();
        last.clear();
        owed.clear();
        timer = 100f;
    }

    public static float amount(String type, Block block){
        float sum = 0f;
        for(int i = 0; i < active.size; i++){
            Research.Boost b = active.get(i);
            if(b.type.equals(type) && (b.blocks.isEmpty() || b.blocks.contains(block))) sum += b.amount;
        }
        return sum;
    }

    static void update(){
        timer += Time.delta;
        if(timer >= 15f){
            timer = 0f;
            active.clear();
            if(ResearchState.mode() != ResearchState.Mode.off){
                for(Research r : Researches.all){
                    if(r.boosts.isEmpty()) continue;
                    int level = r.repeatable ? ResearchState.level(r) : ResearchState.done(r) ? 1 : 0;
                    if(level <= 0) continue;
                    for(Research.Boost base : r.boosts){
                        Research.Boost total = new Research.Boost();
                        total.type = base.type;
                        total.amount = base.amount * level;
                        total.blocks.addAll(base.blocks);
                        active.add(total);
                    }
                }
            }
        }
        if(active.isEmpty() || !state.isPlaying()) return;
        for(Building build : Groups.build){
            if(build.team == state.rules.defaultTeam) apply(build);
        }
    }

    static void apply(Building build){
        if(build instanceof Drill.DrillBuild d){
            float speed = amount("drillSpeed", build.block);
            float change = change(build, d.progress);
            if(change > 0f) d.progress += change * speed;
            else if(change < 0f) extraItems(build, d.dominantItem);
            last.put(build.pos(), d.progress);
        }else if(build instanceof BeamDrill.BeamDrillBuild d){
            float change = change(build, d.time);
            if(change > 0f) d.time += change * amount("drillSpeed", build.block);
            else if(change < 0f) extraItems(build, d.lastItem);
            last.put(build.pos(), d.time);
        }else if(build instanceof GenericCrafter.GenericCrafterBuild c){
            float bonus = amount("craftSpeed", build.block);
            if(bonus <= 0f) return;
            float change = change(build, c.progress);
            if(change > 0f){
                c.progress += change * bonus;
                GenericCrafter block = (GenericCrafter)build.block;
                if(block.outputLiquids != null){
                    for(LiquidStack out : block.outputLiquids){
                        float room = build.block.liquidCapacity - build.liquids.get(out.liquid);
                        build.liquids.add(out.liquid, Math.max(0f, Math.min(room, out.amount * bonus * build.edelta())));
                    }
                }
            }
            last.put(build.pos(), c.progress);
        }else if(build instanceof UnitFactory.UnitFactoryBuild f){
            float change = change(build, f.progress);
            if(change > 0f) f.progress += change * amount("unitSpeed", build.block);
            last.put(build.pos(), f.progress);
        }else if(build instanceof Reconstructor.ReconstructorBuild r){
            float change = change(build, r.progress);
            if(change > 0f) r.progress += change * amount("unitSpeed", build.block);
            last.put(build.pos(), r.progress);
        }else if(Researches.recipes.containsValue(build.block, true)){
            //MultiCrafter, through reflection so the library stays optional
            float bonus = amount("craftSpeed", build.block);
            if(bonus <= 0f) return;
            try{
                var field = build.getClass().getField("progress");
                float value = field.getFloat(build);
                float change = change(build, value);
                if(change > 0f) field.setFloat(build, value += change * bonus);
                last.put(build.pos(), value);
            }catch(Exception e){
                Log.debug("[research-labs] cannot boost @: @", build.block.name, e);
            }
        }
    }

    /** Progress made since the last tick; negative when a cycle just finished. */
    static float change(Building build, float now){
        return now - last.get(build.pos(), now);
    }

    static void extraItems(Building build, @Nullable Item item){
        //items are decided by the host
        if(item == null || net.client()) return;
        float amount = owed.get(build.pos(), 0f) + amount("drillOutput", build.block);
        while(amount >= 1f){
            if(build.items.total() < build.block.itemCapacity) build.offload(item);
            amount -= 1f;
        }
        owed.put(build.pos(), amount);
    }
}
