package researchlabs;

import arc.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;
import mindustry.gen.*;
import mindustry.type.*;

import java.util.*;

import static mindustry.Vars.*;

/**
 * What has been researched.
 * Custom games: kept in the map rules (saved with the game, sent to multiplayer clients).
 * Campaign: the game's own unlock flags, partial progress in settings.
 */
public class ResearchState{
    public enum Mode{ off, campaign, custom }

    static final String modeTag = "rlabs-mode", doneTag = "rlabs-done", multTag = "rlabs-cost", progressTag = "rlabs-p-";

    private static Mode mode = Mode.off;
    private static final ObjectSet<String> done = new ObjectSet<>();
    private static final ObjectSet<UnlockableContent> unlockedCustom = new ObjectSet<>();
    private static boolean loaded, rulesDirty;
    private static float timer, syncTimer;

    public static class Progress{
        public float work;
        public final ObjectIntMap<Item> paid = new ObjectIntMap<>();
    }

    private static final ObjectMap<String, Progress> progress = new ObjectMap<>();

    public static Mode mode(){
        return mode;
    }

    static boolean isHost(){
        return net == null || !net.client();
    }

    public static void reset(){
        mode = Mode.off;
        loaded = false;
        done.clear();
        unlockedCustom.clear();
        progress.clear();
        Enforcer.reset();
    }

    public static void worldLoaded(){
        if(!state.isGame()) return;
        reset();
        loaded = true;
        if(isHost()){
            if(state.isCampaign()){
                mode = Mode.campaign;
            }else{
                boolean off = state.isEditor() || state.rules.editor || state.rules.infiniteResources || state.rules.pvp
                    || !Core.settings.getBool("rlabs-custom", true)
                    || "off".equals(state.rules.tags.get("researchLabs"));
                mode = off ? Mode.off : Mode.custom;
            }
            state.rules.tags.put(modeTag, mode.name());
            if(!state.rules.tags.containsKey(multTag) || state.isCampaign()){
                state.rules.tags.put(multTag, "" + Core.settings.getInt(state.isCampaign() ? "rlabs-cost-campaign" : "rlabs-cost-custom", state.isCampaign() ? 50 : 25));
            }
            rulesDirty = true;
        }
        readRules();
        if(isHost()) Enforcer.apply();
    }

    static void readRules(){
        if(!isHost()){
            try{
                mode = Mode.valueOf(state.rules.tags.get(modeTag, "off"));
            }catch(IllegalArgumentException e){
                mode = Mode.off;
            }
        }
        done.clear();
        unlockedCustom.clear();
        for(String id : state.rules.tags.get(doneTag, "").split(",")){
            if(id.isEmpty()) continue;
            done.add(id);
            Research r = Researches.byId.get(id);
            if(r != null) unlockedCustom.addAll(r.unlocks);
        }
    }

    public static void update(){
        if(!loaded || !state.isGame()) return;
        timer += Time.delta;
        syncTimer += Time.delta;
        if(timer >= 15f){
            timer = 0f;
            if(!isHost()){
                //clients follow the rules sent by the host
                int before = done.size;
                Mode old = mode;
                readRules();
                if(old == Mode.custom && done.size > before) toast(Core.bundle.get("rlabs.finished.generic"));
                progress.clear();
            }else{
                Enforcer.apply();
            }
        }
        if(isHost() && rulesDirty && syncTimer >= 60f){
            syncTimer = 0f;
            rulesDirty = false;
            if(net.server()) Call.setRules(state.rules);
        }
    }

    /** Whether this research system is holding the content back or has released it. */
    public static boolean unlocked(UnlockableContent c){
        if(c.alwaysUnlocked) return true;
        if(mode == Mode.custom) return unlockedCustom.contains(c);
        return c.unlockedHost();
    }

    public static boolean done(Research r){
        if(mode == Mode.custom){
            return done.contains(r.id) || !r.unlocks.contains(c -> !unlocked(c));
        }
        if(r.unlocks.isEmpty()) return Core.settings.getBool("rlabs-done-" + r.id, false);
        return !r.unlocks.contains(c -> !unlocked(c));
    }

    public static boolean parentsDone(Research r){
        //custom games have no sectors, so look straight through sector researches
        return !r.parents.contains(p -> mode == Mode.custom && sectorOnly(p) ? !parentsDone(p) : !done(p));
    }

    public static boolean sectorOnly(Research r){
        return r.unlocks.any() && !r.unlocks.contains(c -> !(c instanceof SectorPreset));
    }

    /** In custom games, an item must be researched before it can pay for other researches. */
    public static boolean costUnlocked(Research r){
        if(mode != Mode.custom) return true;
        for(ItemStack s : r.cost){
            if(!unlocked(s.item) && Researches.owners.containsKey(s.item)) return false;
        }
        return true;
    }

    public static boolean objectivesDone(Research r){
        return mode == Mode.custom || !r.objectives.contains(o -> !o.complete());
    }

    public static boolean available(Research r){
        return !done(r) && parentsDone(r) && objectivesDone(r) && costUnlocked(r)
            && !(mode == Mode.custom && sectorOnly(r));
    }

    static float multiplier(){
        int percent = mode == Mode.off
            ? Core.settings.getInt("rlabs-cost-campaign", 50)
            : Strings.parseInt(state.rules.tags.get(multTag, "100"), 100);
        return percent / 100f;
    }

    public static int cost(ItemStack stack){
        return Math.max(1, Math.round(stack.amount * multiplier()));
    }

    public static float time(Research r){
        return Math.max(1f, r.time * multiplier());
    }

    public static Progress progress(Research r){
        Progress p = progress.get(r.id);
        if(p != null) return p;
        p = new Progress();
        String data = mode == Mode.campaign && isHost()
            ? Core.settings.getString(progressTag + r.id, "")
            : state.rules.tags.get(progressTag + r.id, "");
        for(String part : data.split(";")){
            int split = part.indexOf('=');
            if(split < 0) continue;
            String key = part.substring(0, split), value = part.substring(split + 1);
            if(key.equals("work")){
                p.work = Strings.parseFloat(value, 0f);
            }else{
                Item item = content.item(key);
                if(item != null) p.paid.put(item, Strings.parseInt(value, 0));
            }
        }
        progress.put(r.id, p);
        return p;
    }

    public static void save(Research r){
        Progress p = progress(r);
        StringBuilder out = new StringBuilder("work=").append(p.work);
        for(ItemStack s : r.cost){
            out.append(';').append(s.item.name).append('=').append(p.paid.get(s.item));
        }
        state.rules.tags.put(progressTag + r.id, out.toString());
        if(mode == Mode.campaign) Core.settings.put(progressTag + r.id, out.toString());
        rulesDirty = true;
    }

    /** 0..1, counting both items and lab work. */
    public static float fraction(Research r){
        if(done(r)) return 1f;
        Progress p = progress(r);
        return Math.min(Math.min(1f, p.work / time(r)), paidFraction(r));
    }

    public static float paidFraction(Research r){
        Progress p = progress(r);
        float need = 0f, have = 0f;
        for(ItemStack s : r.cost){
            need += cost(s);
            have += Math.min(cost(s), p.paid.get(s.item));
        }
        return need <= 0f ? 1f : have / need;
    }

    public static void complete(Research r){
        if(!isHost() || done(r)) return;
        if(mode == Mode.custom){
            done.add(r.id);
            unlockedCustom.addAll(r.unlocks);
            state.rules.tags.put(doneTag, done.toSeq().toString(","));
            Enforcer.apply();
        }else if(mode == Mode.campaign){
            for(UnlockableContent c : r.unlocks){
                //recipes are not real content, so no unlock event may be sent for them
                if(Researches.recipes.containsKey(c)) c.quietUnlock();
                else c.unlock();
            }
            if(r.unlocks.isEmpty()) Core.settings.put("rlabs-done-" + r.id, true);
        }
        state.rules.tags.remove(progressTag + r.id);
        Core.settings.remove(progressTag + r.id);
        progress.remove(r.id);
        rulesDirty = true;
        syncTimer = 60f;
        toast(Core.bundle.format("rlabs.finished", r.title));
    }

    static void toast(String text){
        if(!headless && ui != null) ui.hudfrag.showToast(mindustry.gen.Icon.tree, text);
    }
}
