package researchlabs;

import arc.*;
import arc.util.*;
import mindustry.*;
import mindustry.content.*;
import mindustry.game.EventType.*;
import mindustry.gen.*;
import mindustry.mod.*;
import mindustry.type.*;
import mindustry.world.meta.*;

import static mindustry.type.ItemStack.with;

public class ResearchLabsMod extends Mod{
    public static LabBlock researchLab, advancedLab, erekirLab;
    public static ResearchUI ui;

    public ResearchLabsMod(){
        //lets JSON mods write  type: ResearchLab
        ClassMap.classes.put("ResearchLab", LabBlock.class);

        Events.on(ClientLoadEvent.class, e -> {
            Researches.load();
            ui = new ResearchUI();
            ui.setup();
        });
        Events.on(ServerLoadEvent.class, e -> Researches.load());
        Events.on(WorldLoadEvent.class, e -> Core.app.post(ResearchState::worldLoaded));
        Events.on(ResetEvent.class, e -> ResearchState.reset());
        Events.run(Trigger.update, ResearchState::update);
    }

    @Override
    public void loadContent(){
        researchLab = new LabBlock("research-lab"){{
            requirements(Category.effect, with(Items.copper, 40, Items.lead, 25));
            alwaysUnlocked = true;
            size = 2;
            tier = 1;
            speed = 1f;
            itemRate = 10f;
            itemCapacity = 50;
        }};

        erekirLab = new LabBlock("beryllium-lab"){{
            requirements(Category.effect, with(Items.beryllium, 60));
            alwaysUnlocked = true;
            size = 2;
            tier = 1;
            speed = 1f;
            itemRate = 10f;
            itemCapacity = 50;
        }};

        advancedLab = new LabBlock("advanced-lab"){{
            requirements(Category.effect, with(Items.copper, 120, Items.lead, 100, Items.silicon, 80, Items.graphite, 60));
            size = 3;
            tier = 2;
            speed = 3f;
            itemRate = 30f;
            itemCapacity = 100;
            consumePower(3f);
        }};
    }
}
