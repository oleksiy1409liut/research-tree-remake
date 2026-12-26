package researchlabs;

import arc.scene.style.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;
import mindustry.game.Objectives.*;
import mindustry.type.*;

/** One node of the research tree. It can unlock any number of unlockables. */
public class Research{
    public final String id;
    public String title;
    public @Nullable String description, iconName;
    /** Name of the tree (tab) this is shown in. */
    public String tree = "bundles";
    public final Seq<UnlockableContent> unlocks = new Seq<>();
    public final Seq<Research> parents = new Seq<>(), children = new Seq<>();
    /** Item cost before the cost multiplier. */
    public ItemStack[] cost = ItemStack.empty;
    /** Lab work in seconds before the cost multiplier. */
    public float time = 20f;
    public int tier = 1;
    /** Can be researched again and again; boosts add up and the price grows. */
    public boolean repeatable;
    /** How many times it can be researched, 0 or less for no limit. */
    public int levels = 0;
    /** Item cost and lab time are multiplied by this for every level already done. */
    public float costScale = 1.5f;

    /** Bonuses given once this is researched. */
    public final Seq<Boost> boosts = new Seq<>();

    public static class Boost{
        public String type;
        public float amount;
        /** Affected blocks; empty means all. */
        public final ObjectSet<mindustry.world.Block> blocks = new ObjectSet<>();
    }
    /** Generated automatically from the vanilla tech tree, not written in JSON. */
    public boolean auto;
    /** Only checked in campaign. */
    public final Seq<Objective> objectives = new Seq<>();

    /** Raw parent references, resolved after everything is loaded. */
    final Seq<String> parentRefs = new Seq<>();

    public Research(String id){
        this.id = id;
        this.title = id;
    }

    public Drawable icon(){
        return Researches.icon(this);
    }
}
