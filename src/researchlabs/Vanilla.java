package researchlabs;

import arc.*;
import arc.files.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;

import static mindustry.Vars.*;

/**
 * Turns the normal campaign research off and on again.
 * Each system has its own set of unlocks; switching swaps them, so neither is lost.
 */
public class Vanilla{
    public static boolean disabled(){
        return Core.settings.getBool("rlabs-novanilla", false);
    }

    static Fi file(String name){
        return Core.settings.getDataDirectory().child("research-labs").child(name);
    }

    static Seq<UnlockableContent> everything(){
        Seq<UnlockableContent> out = new Seq<>();
        for(Seq<Content> list : content.getContentMap()){
            for(Content c : list) if(c instanceof UnlockableContent u) out.add(u);
        }
        out.addAll(Researches.recipes.orderedKeys());
        return out;
    }

    static ObjectSet<String> snapshot(){
        ObjectSet<String> out = new ObjectSet<>();
        //the stored flag, without "always unlocked" or multiplayer extras
        for(UnlockableContent c : everything()){
            if(Core.settings.getBool(c.name + "-unlocked", false)) out.add(c.name);
        }
        return out;
    }

    /** Only call from the main menu. */
    public static void setDisabled(boolean disable){
        if(disable == disabled() || !state.isMenu()) return;

        Fi save = file(disable ? "vanilla-research.txt" : "lab-research.txt");
        Fi load = file(disable ? "lab-research.txt" : "vanilla-research.txt");

        if(!disable && !load.exists()){
            Log.err("[research-labs] No saved vanilla research found, keeping the current unlocks.");
            Core.settings.put("rlabs-novanilla", false);
            return;
        }

        save.writeString(snapshot().toSeq().toString("\n"), false);
        //one extra copy that is never overwritten by later switches
        if(disable && !file("vanilla-research-first-backup.txt").exists()) save.copyTo(file("vanilla-research-first-backup.txt"));

        ObjectSet<String> restore = load.exists() ? ObjectSet.with(load.readString().split("\n")) : new ObjectSet<>();
        for(UnlockableContent c : everything()){
            boolean want = restore.contains(c.name);
            if(want) c.quietUnlock();
            //a fresh lab campaign only locks what the labs can unlock again
            else if(Researches.owners.containsKey(c)) c.clearUnlock();
        }

        Core.settings.put("rlabs-novanilla", disable);
        Core.settings.forceSave();
    }
}
