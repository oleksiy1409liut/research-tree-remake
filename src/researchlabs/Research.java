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
