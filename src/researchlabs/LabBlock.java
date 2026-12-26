package researchlabs;

import arc.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.ui.layout.*;
import arc.util.*;
import arc.util.io.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.world.*;
import mindustry.world.meta.*;

import static mindustry.Vars.*;

/** A building that performs research. JSON type: ResearchLab */
public class LabBlock extends Block{
    public static final String auto = "*auto";
    static final Stat tierStat = new Stat("rlabs-tier");

    /** Highest research tier this lab can do. */
    public int tier = 1;
    /** Research work done per second. */
    public float speed = 1f;
    /** Items moved into the research per second. */
    public float itemRate = 10f;
    /** Whether the lab may take items from the core. */
    public boolean useCore = true;
    /** If set, only researches of these trees can be done here. */
    public String[] trees;

    public LabBlock(String name){
        super(name);
        update = true;
        solid = true;
        hasItems = true;
        configurable = true;
        saveConfig = false;
        sync = true;
        flags = arc.struct.EnumSet.of(BlockFlag.factory);

        config(String.class, (LabBuild build, String value) -> build.selected = value);
    }

    public boolean canDo(Research r){
        if(r.tier > tier) return false;
        if(trees == null || trees.length == 0) return true;
        for(String t : trees) if(t.equals(r.tree)) return true;
        return false;
    }

    @Override
    public void setStats(){
        super.setStats();
        stats.add(tierStat, tier);
        stats.add(Stat.productionTime, speed, StatUnit.multiplier);
    }

    @Override
    public void setBars(){
        super.setBars();
        addBar("research", (LabBuild build) -> new Bar(
            () -> {
                Research r = build.current();
                return r == null ? Core.bundle.get("rlabs.idle") : r.title + " " + (int)(ResearchState.fraction(r) * 100) + "%";
            },
            () -> Pal.accent,
            () -> {
                Research r = build.current();
                return r == null ? 0f : ResearchState.fraction(r);
            }));
    }

    public class LabBuild extends Building{
        /** Research id, "" for nothing, or auto. */
        public String selected = "";
        private String autoPick = "";
        private float itemCredit, warmup, scan;

        public @Nullable Research current(){
            return Researches.byId.get(selected.equals(auto) ? autoPick : selected);
        }

        boolean usable(Research r){
            return r != null && canDo(r) && ResearchState.available(r);
        }

        /** Cheapest thing this lab can do right now. */
        void pickAuto(){
            Research best = null;
            float score = Float.MAX_VALUE;
            for(Research r : Researches.all){
                if(!usable(r)) continue;
                float s = r.time;
                boolean affordable = true;
                for(ItemStack stack : r.cost){
                    s += ResearchState.cost(stack);
                    int missing = ResearchState.cost(stack) - ResearchState.progress(r).paid.get(stack.item);
                    if(missing > 0 && items.get(stack.item) <= 0 && (core() == null || core().items.get(stack.item) <= 0)) affordable = false;
                }
                if(affordable && s < score){
                    best = r;
                    score = s;
                }
            }
            autoPick = best == null ? "" : best.id;
        }

        @Override
        public void updateTile(){
            boolean working = false;
            if(!net.client() && team == state.rules.defaultTeam && ResearchState.mode() != ResearchState.Mode.off){
                if(selected.equals(auto)){
                    scan += delta();
                    if(scan >= 60f || (current() != null && ResearchState.done(current()))){
                        scan = 0f;
                        if(!usable(current()) || ResearchState.fraction(current()) <= 0f) pickAuto();
                    }
                }
                Research r = current();
                if(usable(r) && efficiency > 0f) working = research(r);
            }else if(net.client()){
                working = current() != null && efficiency > 0f && !ResearchState.done(current());
            }
            warmup = Mathf.approachDelta(warmup, working ? 1f : 0f, 0.05f);
        }

        boolean research(Research r){
            ResearchState.Progress p = ResearchState.progress(r);
            boolean changed = false;

            itemCredit = Math.min(itemCredit + itemRate * edelta() / 60f, Math.max(1f, itemRate));
            for(ItemStack stack : r.cost){
                int missing = ResearchState.cost(stack) - p.paid.get(stack.item);
                int budget = Math.min(missing, (int)itemCredit);
                if(budget <= 0) continue;
                int own = Math.min(budget, items.get(stack.item));
                if(own > 0) items.remove(stack.item, own);
                int fromCore = 0;
                if(useCore && core() != null && own < budget){
                    fromCore = Math.min(budget - own, core().items.get(stack.item));
                    if(fromCore > 0) core().items.remove(stack.item, fromCore);
                }
                int moved = own + fromCore;
                if(moved > 0){
                    p.paid.increment(stack.item, 0, moved);
                    itemCredit -= moved;
                    changed = true;
                }
            }

            float total = ResearchState.time(r);
            float limit = total * ResearchState.paidFraction(r);
            if(p.work < limit){
                p.work = Math.min(limit, p.work + speed * edelta() / 60f);
                changed = true;
            }

            if(changed) ResearchState.save(r);
            if(p.work >= total - 0.001f && ResearchState.paidFraction(r) >= 1f){
                ResearchState.complete(r);
                if(!selected.equals(auto)) configureAny("");
                return false;
            }
            return changed;
        }

        @Override
        public boolean shouldConsume(){
            Research r = current();
            return enabled && r != null && !ResearchState.done(r);
        }

        @Override
        public boolean acceptItem(Building source, Item item){
            Research r = current();
            if(r == null || ResearchState.done(r) || items.get(item) >= itemCapacity) return false;
            for(ItemStack stack : r.cost){
                if(stack.item == item) return items.get(item) < ResearchState.cost(stack) - ResearchState.progress(r).paid.get(item);
            }
            return false;
        }

        @Override
        public void draw(){
            super.draw();
            if(warmup > 0.001f){
                Draw.z(Layer.blockOver);
                Draw.color(Pal.accent);
                Draw.alpha(warmup);
                float radius = size * tilesize / 5f;
                Lines.stroke(1.2f * warmup);
                Lines.poly(x, y, 6, radius, Time.time * 1.5f);
                Fill.circle(x, y, 1f + Mathf.absin(6f, 1f));
                Draw.reset();
            }
        }

        @Override
        public void buildConfiguration(Table table){
            table.button(Icon.tree, Styles.clearTogglei, () -> {
                if(ResearchLabsMod.ui != null) ResearchLabsMod.ui.show(this);
                control.input.config.hideConfig();
            }).size(48f);
            table.button(Icon.refresh, Styles.clearTogglei, () -> configure(selected.equals(auto) ? "" : auto))
                .size(48f).checked(b -> selected.equals(auto)).tooltip("@rlabs.auto");
            table.button(Icon.cancel, Styles.clearTogglei, () -> configure("")).size(48f);
        }

        @Override
        public void write(Writes write){
            super.write(write);
            write.str(selected);
        }

        @Override
        public void read(Reads read, byte revision){
            super.read(read, revision);
            selected = read.str();
        }
    }
}
