package net.ofatech.controlcore.application.saves;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.DamagedSave;
import net.ofatech.controlcore.api.ProtectedSave;
import net.ofatech.controlcore.api.SaveCopy;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class SavesCommand implements ModCommand {

    private final SaveAdmin saves;
    private final Texts texts;

    public SavesCommand(SaveAdmin saves, Texts texts) {
        this.saves = saves;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-saves")
                .description(
                        "List the saves that are not being kept, the damaged ones and the copies made before upgrades");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!saves.mayManage(who)) {
            return Result.failure(SaveAdmin.forbidden());
        }
        List<String> lines = new ArrayList<>();
        List<ProtectedSave> blocked = saves.protectedSaves(who);
        List<DamagedSave> damaged = saves.damagedSaves(who);
        List<String> failing = saves.unsaved(who);
        if (blocked.isEmpty() && damaged.isEmpty() && failing.isEmpty()) {
            lines.add(tr.t("controlcore.saves.all_kept"));
        }
        failing.forEach(file -> lines.add("- " + tr.t("controlcore.saves.failing_line", "save", file)));
        if (!blocked.isEmpty()) {
            lines.add(tr.t("controlcore.saves.protected_header"));
            blocked.forEach(save -> lines.add("- " + save.modId() + ": " + saves.describe(save, save.save(), tr)));
        }
        if (!damaged.isEmpty()) {
            lines.add(tr.t("controlcore.saves.damaged_header"));
            damaged.forEach(save ->
                    lines.add("- " + save.modId() + ": " + saves.describe(save, save.save(), save.keptAs(), tr)));
        }
        List<SaveCopy> copies = saves.copies(who);
        if (!copies.isEmpty()) {
            lines.add(tr.t("controlcore.saves.copies_header"));
            copies.forEach(copy ->
                    lines.add("- " + copy.id() + " · " + copy.modId() + ": " + saves.describe(copy, copy.save(), tr)));
        }
        return Result.success(Reply.of(String.join("\n", lines)));
    }
}
