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
    /** Combined work per second of every lab busy with a research, and how many there are. */
    public static float[] labsOn(Research r){
        float[] out = {0f, 0f};
        Groups.build.each(b -> {
            if(b instanceof LabBuild lab && lab.team == state.rules.defaultTeam && lab.warmup > 0.05f && lab.current() == r){
                out[0] += lab.rate();
                out[1]++;
            }
        });
        return out;
    }

    public static String timeText(Research r){
        float left = Math.max(0f, ResearchState.time(r) - ResearchState.progress(r).work);
        float[] labs = labsOn(r);
        if(labs[0] <= 0f) return Core.bundle.get("rlabs.waiting");
        return Core.bundle.format("rlabs.left", Mathf.ceil(left / labs[0]), (int)labs[1]);
    }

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
    public String[] trees = {};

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
                return r == null ? Core.bundle.get("rlabs.idle") : (int)(ResearchState.fraction(r) * 100) + "% " + (r.repeatable ? "Lv " + (ResearchState.level(r) + 1) + ", " : "") + build.barText(r);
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
        private float warmup, scan, textAge = 100f;
        private String text = "";

        String barText(Research r){
            //counting the labs means going through every building, so not every frame
            textAge += Time.delta;
            if(textAge >= 20f){
                textAge = 0f;
                text = timeText(r);
            }
            return text;
        }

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
                float s = ResearchState.time(r);
                boolean affordable = true;
                for(ItemStack stack : r.cost){
                    s += ResearchState.cost(r, stack);
                    int missing = ResearchState.cost(r, stack) - ResearchState.progress(r).paid.get(stack.item);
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

        /** Work per second this lab adds right now. */
        float rate(){
            return speed * (1f + Boosts.amount("labSpeed", block)) * efficiency * timeScale;
        }

        /**
         * All item types are used up side by side, in proportion to the progress made.
         * A missing type stalls the research, and every lab on it adds its own speed.
         */
        boolean research(Research r){
            ResearchState.Progress p = ResearchState.progress(r);
            float total = ResearchState.time(r);
            float target = Math.min(total, p.work + speed * (1f + Boosts.amount("labSpeed", block)) * edelta() / 60f);

            for(ItemStack stack : r.cost){
                int need = ResearchState.cost(r, stack), paid = p.paid.get(stack.item);
                int have = paid + items.get(stack.item) + (useCore && core() != null ? core().items.get(stack.item) : 0);
                if(have < need) target = Math.min(target, total * have / need);
            }
            boolean finish = p.work >= total - 0.001f && ResearchState.paidFraction(r) >= 1f;
            if(target <= p.work && !finish) return false;

            for(ItemStack stack : r.cost){
                int need = ResearchState.cost(r, stack), paid = p.paid.get(stack.item);
                int wanted = Math.min(need, Mathf.ceil(need * (target / total) - 0.001f)) - paid;
                if(wanted <= 0) continue;
                int own = Math.min(wanted, items.get(stack.item));
                if(own > 0) items.remove(stack.item, own);
                int fromCore = 0;
                if(useCore && core() != null && own < wanted){
                    fromCore = Math.min(wanted - own, core().items.get(stack.item));
                    if(fromCore > 0) core().items.remove(stack.item, fromCore);
                }
                p.paid.increment(stack.item, 0, own + fromCore);
            }
            p.work = Math.max(p.work, target);
            ResearchState.save(r);

            if(p.work >= total - 0.001f && ResearchState.paidFraction(r) >= 1f){
                ResearchState.complete(r);
                //a repeatable research carries straight on with its next level
                if(!selected.equals(auto) && ResearchState.done(r)) configureAny("");
                return false;
            }
            return true;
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
                if(stack.item == item) return items.get(item) < ResearchState.cost(r, stack) - ResearchState.progress(r).paid.get(item);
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
