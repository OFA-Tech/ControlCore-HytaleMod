package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.saves.SaveAdmin;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class SettingsCheckCommand implements ModCommand {

    private static final int MOST_LINES = 30;

    private final SettingsCheck check;
    private final SettingsRegistry settings;
    private final SaveAdmin saves;
    private final Texts texts;

    public SettingsCheckCommand(SettingsCheck check, SettingsRegistry settings, SaveAdmin saves, Texts texts) {
        this.check = check;
        this.settings = settings;
        this.saves = saves;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-settings-check")
                .description("List unknown keys and wrong values in ControlCore's settings files; admins only");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!saves.mayManage(who)) {
            return Result.failure(Error.forbidden(
                    "Settings.Forbidden",
                    Text.key(
                            "controlcore.errors.settings.check_forbidden",
                            "Only admins can check the settings files.")));
        }
        List<SettingsCheck.Issue> issues = check.check();
        if (issues.isEmpty()) {
            return Result.success(Reply.of(tr.t("controlcore.settings_check.none")));
        }
        List<String> lines = new ArrayList<>();
        issues.stream().limit(MOST_LINES).forEach(issue -> lines.add(line(issue, tr)));
        if (issues.size() > MOST_LINES) {
            lines.add(tr.t("controlcore.settings_check.more", "count", Integer.toString(issues.size() - MOST_LINES)));
        }
        lines.add(tr.t("controlcore.settings_check.stopped"));
        return Result.success(Reply.of(String.join("\n", lines)));
    }

    private String line(SettingsCheck.Issue issue, Translator tr) {
        String file = issue.file().fileName();
        String at = Integer.toString(issue.line());
        if (!issue.unknownKey()) {
            return tr.t(
                    "controlcore.settings_check.wrong",
                    "file",
                    file,
                    "line",
                    at,
                    "key",
                    issue.key(),
                    "expected",
                    issue.expected());
        }
        String mod = settings.modName(issue.namespace()).fallbackText();
        String text = issue.key().isEmpty()
                ? tr.t("controlcore.settings_check.unnamed", "file", file, "line", at)
                : tr.t("controlcore.settings_check.unknown", "file", file, "line", at, "key", issue.key(), "mod", mod);
        return text
                + issue.suggestion()
                        .map(suggestion -> " " + tr.t("controlcore.settings_check.suggest", "suggestion", suggestion))
                        .orElse("");
    }
}
