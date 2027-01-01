package researchlabs;

import arc.*;
import arc.graphics.*;
import arc.graphics.g2d.*;
import arc.math.*;
import arc.scene.*;
import arc.scene.ui.*;
import arc.scene.ui.layout.*;
import arc.struct.*;
import arc.util.*;
import mindustry.ctype.*;
import mindustry.game.Objectives.*;
import mindustry.gen.*;
import mindustry.graphics.*;
import mindustry.type.*;
import mindustry.ui.*;
import mindustry.ui.dialogs.*;
import researchlabs.LabBlock.*;

import static mindustry.Vars.*;

public class ResearchUI{
    BaseDialog dialog;
    @Nullable LabBuild lab;
    String tree = "buildings", search = "";
    float zoom = 1f;
    final Table treeHolder = new Table(), top = new Table();

    void setup(){
        dialog = new BaseDialog("@rlabs.title");
        dialog.addCloseButton();
        dialog.setBackground(Styles.black9);
        dialog.buttons.button("-", () -> zoom(0.8f)).size(64f);
        dialog.buttons.button("+", () -> zoom(1.25f)).size(64f);
        dialog.cont.add(top).growX().row();
        dialog.cont.add(treeHolder).grow();
        dialog.shown(this::rebuild);
        dialog.resized(this::rebuild);

        Vars_ui().menufrag.addButton("@rlabs.title", Icon.tree, () -> show(null));
        Vars_ui().paused.shown(() -> {
            Vars_ui().paused.cont.row();
            Vars_ui().paused.cont.button("@rlabs.title", Icon.tree, () -> show(null)).colspan(2).width(450f).height(55f);
        });
        //with vanilla research off, every "tech tree" button opens this tree instead
        Vars_ui().research.shown(() -> {
            if(Vanilla.disabled()) Core.app.post(() -> {
                Vars_ui().research.hide();
                show(null);
            });
        });

        Vars_ui().settings.addCategory("@rlabs.title", Icon.tree, table -> {
            table.checkPref("rlabs-custom", true);
            table.sliderPref("rlabs-cost-custom", 25, 5, 200, 5, i -> i + "%");
            table.sliderPref("rlabs-cost-campaign", 50, 5, 200, 5, i -> i + "%");
            table.row();
            table.button(b -> b.label(() -> Core.bundle.get(Vanilla.disabled() ? "rlabs.vanilla.enable" : "rlabs.vanilla.disable")), Styles.defaultb, this::toggleVanilla)
                .width(360f).height(60f).padTop(10f);
            table.row();
        });
    }

    static mindustry.core.UI Vars_ui(){
        return mindustry.Vars.ui;
    }

    public void show(@Nullable LabBuild from){
        lab = from;
        dialog.show();
    }

    void toggleVanilla(){
        if(!state.isMenu()){
            Vars_ui().showInfo("@rlabs.vanilla.menuonly");
            return;
        }
        boolean disable = !Vanilla.disabled();
        //restoring always works, but locking the campaign without a lab would be a dead end
        if(disable && !ResearchLabsMod.hasStarterLab()){
            Vars_ui().showInfo("@rlabs.nolabs");
            return;
        }
        Vars_ui().showConfirm("@confirm", disable ? "@rlabs.vanilla.confirm.disable" : "@rlabs.vanilla.confirm.enable", () -> {
            Vanilla.setDisabled(disable);
            if(dialog.isShown()) rebuild();
        });
    }

    void zoom(float factor){
        zoom = Math.max(0.4f, Math.min(1.6f, zoom * factor));
        rebuild();
    }

    Seq<String> trees(){
        Seq<String> out = Seq.with("buildings", "units", "items", "recipes", "bundles", "boosts", "sectors");
        for(Research r : Researches.all) out.addUnique(r.tree);
        out.removeAll(t -> !Researches.all.contains(r -> r.tree.equals(t)));
        if(!state.isMenu() && !state.isCampaign()) out.remove("sectors");
        return out;
    }

    static String treeName(String tree){
        return Core.bundle.get("rlabs.tree." + tree, tree);
    }

    void rebuild(){
        Seq<String> trees = trees();
        if(!trees.contains(tree) && trees.any()) tree = trees.first();

        top.clearChildren();
        top.pane(Styles.noBarPane, t -> {
            for(String name : trees){
                t.button(treeName(name), Styles.flatTogglet, () -> {
                    tree = name;
                    rebuild();
                }).checked(b -> tree.equals(name)).height(46f).minWidth(110f).pad(2f);
            }
        }).growX().height(54f).minHeight(54f).scrollY(false).row();
        top.table(t -> {
            t.image(Icon.zoom).padRight(6f);
            t.field(search, text -> {
                search = text;
                rebuildTree();
            }).growX().maxWidth(320f);
            if(state.isMenu()){
                t.button(Vanilla.disabled() ? "@rlabs.vanilla.enable" : "@rlabs.vanilla.disable", Styles.flatt, this::toggleVanilla)
                    .height(46f).width(260f).padLeft(8f);
            }
        }).growX().row();
        if(!Researches.errors.isEmpty()){
            top.button(Core.bundle.format("rlabs.errors", Researches.errors.size), Styles.flatt,
                () -> Vars_ui().showText("@rlabs.errortitle", Researches.errors.toString("\n"))).height(40f).growX().row();
        }
        String hint = !ResearchLabsMod.hasStarterLab() ? "rlabs.nolabs" : lab != null ? "rlabs.hint.lab" : state.isMenu() ? "rlabs.hint.menu"
            : ResearchState.mode() == ResearchState.Mode.off ? "rlabs.hint.off" : "rlabs.hint.view";
        top.add("@" + hint).color(Color.lightGray).wrap().growX().pad(4f);

        rebuildTree();
    }

    /** Researched state that also works from the main menu. */
    boolean satisfied(Research r){
        return r.repeatable ? ResearchState.level(r) > 0 : done(r);
    }

    boolean done(Research r){
        if(state.isMenu()){
            if(r.repeatable) return r.levels > 0 && ResearchState.level(r) >= r.levels;
            if(r.boosts.any() || r.unlocks.isEmpty()) return Core.settings.getBool("rlabs-done-" + r.id, false);
            return !r.unlocks.contains(c -> !c.unlocked());
        }
        return ResearchState.done(r);
    }

    void rebuildTree(){
        treeHolder.clearChildren();
        float size = 68f * zoom, gapX = 46f * zoom, gapY = 14f * zoom;

        Seq<Research> shown = Researches.all.select(r -> r.tree.equals(tree));
        if(!search.isEmpty()){
            String query = search.toLowerCase();
            shown = shown.select(r -> Strings.stripColors(r.title).toLowerCase().contains(query));
        }
        ObjectSet<Research> set = shown.asSet();

        //each node hangs under its nearest requirement in the same tab
        ObjectMap<Research, Seq<Research>> kids = new ObjectMap<>();
        Seq<Research> roots = new Seq<>();
        for(Research r : shown){
            Research p = r.parents.find(set::contains);
            if(p == null) roots.add(r);
            else kids.get(p, Seq::new).add(r);
        }

        //left to right: column = depth, leaves get their own row
        ObjectMap<Research, float[]> pos = new ObjectMap<>();
        float[] row = {0f};
        int[] depth = {0};
        for(Research root : roots) place(root, 0, kids, pos, row, depth);

        float stepX = size + gapX, stepY = size + gapY;
        float treeWidth = (depth[0] + 1) * stepX + gapX, treeHeight = Math.max(1f, row[0]) * stepY + gapY;

        WidgetGroup group = new WidgetGroup(){
            @Override
            public float getPrefWidth(){
                return Scl.scl(treeWidth);
            }

            @Override
            public float getPrefHeight(){
                return Scl.scl(treeHeight);
            }

            @Override
            public void draw(){
                validate();
                Lines.stroke(Scl.scl(3f * zoom));
                for(var e : kids){
                    float[] a = pos.get(e.key);
                    for(Research child : e.value){
                        float[] b = pos.get(child);
                        float x1 = x + Scl.scl(a[0] * stepX + gapX + size), y1 = y + Scl.scl(treeHeight - a[1] * stepY - gapY - size / 2f);
                        float x2 = x + Scl.scl(b[0] * stepX + gapX), y2 = y + Scl.scl(treeHeight - b[1] * stepY - gapY - size / 2f);
                        float mid = x2 - Scl.scl(gapX / 2f);
                        Draw.color(satisfied(child) ? Pal.accent : Pal.darkishGray, parentAlpha);
                        Lines.line(x1, y1, mid, y1);
                        Lines.line(mid, y1, mid, y2);
                        Lines.line(mid, y2, x2, y2);
                    }
                }
                Draw.reset();
                super.draw();
            }
        };

        for(Research r : shown){
            float[] p = pos.get(r);
            ImageButton button = new ImageButton(r.icon(), Styles.squarei);
            button.resizeImage(size * 0.65f);
            button.clicked(() -> info(r));
            button.update(() -> {
                boolean finished = done(r);
                boolean open = !finished && (state.isMenu() ? !r.parents.contains(o -> !satisfied(o)) : ResearchState.available(r));
                button.setColor(finished ? Color.green : open ? Pal.accent : Color.lightGray);
                button.getImage().setColor(finished || open ? Color.white : Color.lightGray);
            });
            button.addListener(new Tooltip(t -> t.background(Styles.black6).margin(6f).add(r.title)));
            if(r.repeatable){
                Label level = new Label("");
                level.setFontScale(0.8f * zoom);
                level.touchable = arc.scene.event.Touchable.disabled;
                level.setAlignment(Align.bottomRight);
                level.update(() -> level.setText("" + ResearchState.level(r)));
                button.addChild(level);
                level.setBounds(0f, Scl.scl(4f * zoom), Scl.scl(size - 6f * zoom), Scl.scl(20f * zoom));
            }
            group.addChild(button);
            button.setBounds(Scl.scl(p[0] * stepX + gapX), Scl.scl(treeHeight - p[1] * stepY - gapY - size), Scl.scl(size), Scl.scl(size));
        }

        if(shown.isEmpty()){
            treeHolder.add("@none.found");
            return;
        }
        ScrollPane pane = new ScrollPane(group);
        pane.setOverscroll(false, false);
        treeHolder.add(pane).grow();
        treeHolder.validate();
        //start at the top
        Core.app.post(() -> {
            pane.validate();
            pane.setScrollY(0f);
            pane.updateVisualScroll();
        });
    }

    float place(Research r, int column, ObjectMap<Research, Seq<Research>> kids, ObjectMap<Research, float[]> pos, float[] row, int[] depth){
        depth[0] = Math.max(depth[0], column);
        Seq<Research> list = kids.get(r);
        float y;
        if(list == null){
            y = row[0]++;
        }else{
            float first = -1f, last = 0f;
            for(Research child : list){
                last = place(child, column + 1, kids, pos, row, depth);
                if(first < 0f) first = last;
            }
            y = (first + last) / 2f;
        }
        pos.put(r, new float[]{column, y});
        return y;
    }

    void info(Research r){
        BaseDialog info = new BaseDialog(r.title);
        info.cont.pane(t -> {
            t.defaults().left().growX().pad(3f);
            t.image(r.icon()).size(64f).scaling(Scaling.fit).center().row();
            if(r.description != null) t.add(r.description).wrap().color(Color.lightGray).row();

            if(r.repeatable){
                t.label(() -> Core.bundle.format("rlabs.level", ResearchState.level(r), r.levels > 0 ? "" + r.levels : Core.bundle.get("rlabs.nolimit"))).row();
                t.add(Core.bundle.format("rlabs.scale", Strings.autoFixed(r.costScale, 2))).color(Color.lightGray).wrap().row();
            }
            if(r.boosts.any()){
                t.add("@rlabs.boosts").color(Pal.accent).row();
                for(Research.Boost boost : r.boosts){
                    String amount = boost.type.equals("drillOutput") ? "+" + Strings.autoFixed(boost.amount, 2) : "+" + Math.round(boost.amount * 100) + "%";
                    String target = boost.blocks.isEmpty() ? "" : " (" + boost.blocks.toSeq().map(b -> b.localizedName).toString(", ") + ")";
                    if(r.repeatable){
                        int level = ResearchState.level(r);
                        String now = boost.type.equals("drillOutput") ? "+" + Strings.autoFixed(boost.amount * level, 2) : "+" + Math.round(boost.amount * level * 100) + "%";
                        target += " " + Core.bundle.format("rlabs.perlevel", now);
                    }
                    t.add(amount + " " + Core.bundle.get("rlabs.boost." + boost.type) + target).wrap().row();
                }
            }
            if(r.unlocks.any()) t.add("@rlabs.unlocks").color(Pal.accent).row();
            for(UnlockableContent c : r.unlocks){
                t.table(line -> {
                    line.left();
                    line.image(Researches.iconOf(c)).size(32f).scaling(Scaling.fit).padRight(8f);
                    line.add(c.localizedName).growX().wrap();
                }).row();
            }

            if(r.parents.any() || r.objectives.any()){
                t.add("@rlabs.requires").color(Pal.accent).row();
                for(Research p : r.parents){
                    t.add((satisfied(p) ? "[green]" + Iconc.ok + " " : "[scarlet]" + Iconc.cancel + " ") + "[]" + p.title).wrap().row();
                }
                if(state.isCampaign() || state.isMenu()){
                    for(Objective o : r.objectives){
                        t.add((o.complete() ? "[green]" + Iconc.ok + " " : "[scarlet]" + Iconc.cancel + " ") + "[]" + o.display()).wrap().row();
                    }
                }
            }

            boolean inGame = !state.isMenu();
            if(inGame && !ResearchState.costUnlocked(r)){
                for(ItemStack s : r.cost){
                    if(!ResearchState.unlocked(s.item)) t.add("[scarlet]" + Iconc.cancel + " []" + Core.bundle.format("rlabs.needitem", s.item.localizedName)).wrap().row();
                }
            }
            t.add("@rlabs.cost").color(Pal.accent).row();
            for(ItemStack s : r.cost){
                t.table(line -> {
                    line.left();
                    line.image(s.item.uiIcon).size(32f).padRight(8f);
                    line.label(() -> {
                        int need = ResearchState.cost(r, s);
                        int paid = !inGame ? 0 : done(r) ? need : ResearchState.progress(r).paid.get(s.item);
                        return s.item.localizedName + "  " + Math.min(paid, need) + " / " + need;
                    }).growX();
                }).row();
            }
            int count = 0;
            for(ItemStack s : r.cost) count += ResearchState.cost(r, s);
            if(count > 0) t.add(Core.bundle.format("rlabs.peritem", Strings.autoFixed(Math.round(ResearchState.time(r) / count * 100f) / 100f, 2))).row();
            t.add(Core.bundle.format("rlabs.time", Mathf.ceil(ResearchState.time(r)), r.tier)).wrap().row();
            if(inGame) t.label(() -> done(r) ? "100%" : (int)(ResearchState.fraction(r) * 100) + "% " + LabBlock.timeText(r)).wrap().row();
        }).width(Math.min(460f, Core.graphics.getWidth() / Scl.scl() - 40f)).grow();

        info.addCloseButton();
        if(lab != null && lab.isValid()){
            LabBuild target = lab;
            LabBlock block = (LabBlock)target.block;
            info.buttons.button("@rlabs.research", Icon.ok, () -> {
                target.configure(r.id);
                info.hide();
                dialog.hide();
            }).size(210f, 64f).disabled(b -> !block.canDo(r) || !ResearchState.available(r));
        }
        info.show();
    }
}
