package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.hub.HubPages.Added;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class HubPageCommand implements ModCommand {

    private final HubPages pages;
    private final SettingsRegistry settings;
    private final SettingPermissionPolicy policy;
    private final Texts texts;

    public HubPageCommand(HubPages pages, SettingsRegistry settings, SettingPermissionPolicy policy, Texts texts) {
        this.pages = pages;
        this.settings = settings;
        this.policy = policy;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-hub-page")
                .description("Show, hide, pin or move a page that a mod adds to the hub")
                .arg("page", ArgType.STRING, "The page's id, for example vampires:clan")
                .optionalArg(HubPages.ENABLED, ArgType.BOOLEAN, "false hides the page from everyone")
                .optionalArg(HubPages.PINNED, ArgType.BOOLEAN, "true gives the page its own entry in the menu")
                .optionalArg(HubPages.ORDER, ArgType.INTEGER, "The page's place; lower comes first");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!HubPagesCommand.mayManage(policy, who)) {
            return HubPagesCommand.forbidden();
        }
        Optional<Added> page = pages.added(context.string("page"));
        if (page.isEmpty()) {
            return HubMenu.unknownPage(context.string("page"));
        }
        SettingsEditor editor = policy.editor(settings, who);
        for (String key : List.of(HubPages.ENABLED, HubPages.PINNED, HubPages.ORDER)) {
            Optional<Object> value = context.arg(key);
            if (value.isEmpty()) {
                continue;
            }
            var written = editor.write(
                    HubPages.settingId(page.get().page().id(), key),
                    Optional.empty(),
                    value.get().toString());
            if (written.isFailure()) {
                return Result.failure(written.error());
            }
        }
        return Result.success(Reply.of(HubPagesCommand.line(pages, page.get(), texts.forSender(context.sender()))));
    }
}
