package researchlabs;

import arc.*;
import arc.util.*;
import mindustry.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.io.SaveFileReader;
import mindustry.mod.*;
import mindustry.world.Block;

public class ResearchLabsMod extends Mod{
    public static ResearchUI ui;

    public ResearchLabsMod(){
        //lets JSON mods write  type: ResearchLab
        ClassMap.classes.put("ResearchLab", LabBlock.class);

        Events.on(ClientLoadEvent.class, e -> {
            keepOldLabs();
            Researches.load();
            ui = new ResearchUI();
            ui.setup();
        });
        Events.on(ServerLoadEvent.class, e -> {
            keepOldLabs();
            Researches.load();
        });
        Events.on(WorldLoadEvent.class, e -> Core.app.post(ResearchState::worldLoaded));
        Events.on(ResetEvent.class, e -> ResearchState.reset());
        Events.run(Trigger.update, ResearchState::update);
    }

    /**
     * The mod ships no labs itself. Without a lab that is buildable from the start
     * nothing could ever be researched, so the research system stays off.
     */
    public static boolean hasStarterLab(){
        return Vars.content.blocks().contains(b -> b instanceof LabBlock && b.alwaysUnlocked && b.requirements.length > 0);
    }

    /** The labs used to be part of this mod: keeps them in old saves. */
    static void keepOldLabs(){
        for(Block b : Vars.content.blocks()){
            if(!(b instanceof LabBlock) || b.minfo.mod == null) continue;
            String name = b.name.substring(b.minfo.mod.name.length() + 1);
            if(name.equals("research-lab") || name.equals("beryllium-lab") || name.equals("advanced-lab")){
                SaveFileReader.fallback.put("research-labs-" + name, b.name);
                SaveFileReader.fallback.put("library-of-oleksia-" + name, b.name);
            }
        }
    }
}
