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
    private static int levelsSeen = -1;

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
        levelsSeen = -1;
        done.clear();
        unlockedCustom.clear();
        progress.clear();
        Enforcer.reset();
        Boosts.reset();
    }

    public static void worldLoaded(){
        if(!state.isGame()) return;
        reset();
        loaded = true;
        if(isHost()){
            if(state.isCampaign()){
                mode = ResearchLabsMod.hasStarterLab() ? Mode.campaign : Mode.off;
            }else{
                boolean off = !ResearchLabsMod.hasStarterLab() || state.isEditor() || state.rules.editor || state.rules.infiniteResources || state.rules.pvp
                    || !Core.settings.getBool("rlabs-custom", true)
                    || "off".equals(state.rules.tags.get("researchLabs"));
                mode = off ? Mode.off : Mode.custom;
            }
            state.rules.tags.put(modeTag, mode.name());
            if(!state.rules.tags.containsKey(multTag) || state.isCampaign()){
                state.rules.tags.put(multTag, "" + Core.settings.getInt(state.isCampaign() ? "rlabs-cost-campaign" : "rlabs-cost-custom", state.isCampaign() ? 50 : 25));
            }
            if(mode == Mode.campaign){
                for(Research r : Researches.all){
                    if(Core.settings.getBool("rlabs-done-" + r.id, false)) state.rules.tags.put(flagTag + r.id, "1");
                    else state.rules.tags.remove(flagTag + r.id);
                    int level = Core.settings.getInt(levelTag + r.id, 0);
                    if(level > 0) state.rules.tags.put(levelTag + r.id, "" + level);
                    else state.rules.tags.remove(levelTag + r.id);
                }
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
        Boosts.update();
        timer += Time.delta;
        syncTimer += Time.delta;
        if(timer >= 15f){
            timer = 0f;
            if(!isHost()){
                //clients follow the rules sent by the host
                int before = done.size;
                Mode old = mode;
                readRules();
                int levelsNow = 0;
                for(Research r : Researches.all) if(r.repeatable) levelsNow += level(r);
                boolean levelUp = levelsSeen >= 0 && levelsNow > levelsSeen;
                levelsSeen = levelsNow;
                if(old == Mode.custom && (done.size > before || levelUp)) toast(Core.bundle.get("rlabs.finished.generic"));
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

    static final String flagTag = "rlabs-flag-";

    /** For researches that unlock nothing or also boost: whether the labs themselves finished it. */
    public static boolean flag(Research r){
        if(mode == Mode.custom) return done.contains(r.id);
        if(!state.isMenu() && !isHost()) return state.rules.tags.containsKey(flagTag + r.id);
        return Core.settings.getBool("rlabs-done-" + r.id, false);
    }

    static final String levelTag = "rlabs-lvl-";

    /** How many times a repeatable research has been finished. */
    public static int level(Research r){
        if(mode == Mode.custom || (!state.isMenu() && !isHost())){
            return Strings.parseInt(state.rules.tags.get(levelTag + r.id, "0"), 0);
        }
        return Core.settings.getInt(levelTag + r.id, 0);
    }

    /** Good enough for researches that require this one: repeatable ones count after the first level. */
    public static boolean satisfied(Research r){
        return r.repeatable ? level(r) > 0 : done(r);
    }

    /** Nothing left to research here. */
    public static boolean done(Research r){
        if(r.repeatable) return r.levels > 0 && level(r) >= r.levels;
        if(r.boosts.any()) return flag(r);
        if(mode == Mode.custom){
            return done.contains(r.id) || !r.unlocks.contains(c -> !unlocked(c));
        }
        if(r.unlocks.isEmpty()) return flag(r);
        return !r.unlocks.contains(c -> !unlocked(c));
    }

    public static boolean parentsDone(Research r){
        //custom games have no sectors, so look straight through sector researches
        return !r.parents.contains(p -> mode == Mode.custom && sectorOnly(p) ? !parentsDone(p) : !satisfied(p));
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

    static double levelScale(Research r){
        return r.repeatable ? Math.pow(r.costScale, level(r)) : 1.0;
    }

    public static int cost(Research r, ItemStack stack){
        return (int)Math.max(1, Math.min(1_000_000_000L, Math.round(stack.amount * multiplier() * levelScale(r))));
    }

    public static float time(Research r){
        return (float)Math.max(1.0, Math.min(1.0e9, r.time * multiplier() * levelScale(r)));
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
            need += cost(r, s);
            have += Math.min(cost(r, s), p.paid.get(s.item));
        }
        return need <= 0f ? 1f : have / need;
    }

    public static void complete(Research r){
        if(!isHost() || done(r)) return;
        int next = level(r) + 1;
        if(r.repeatable){
            state.rules.tags.put(levelTag + r.id, "" + next);
            if(mode == Mode.campaign) Core.settings.put(levelTag + r.id, next);
        }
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
            if(!r.repeatable && (r.unlocks.isEmpty() || r.boosts.any())){
                Core.settings.put("rlabs-done-" + r.id, true);
                state.rules.tags.put(flagTag + r.id, "1");
            }
        }
        state.rules.tags.remove(progressTag + r.id);
        Core.settings.remove(progressTag + r.id);
        progress.remove(r.id);
        rulesDirty = true;
        syncTimer = 60f;
        toast(Core.bundle.format("rlabs.finished", r.repeatable ? r.title + " " + next : r.title));
    }

    static void toast(String text){
        if(!headless && ui != null) ui.hudfrag.showToast(mindustry.gen.Icon.tree, text);
    }
}
