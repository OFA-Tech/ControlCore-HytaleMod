package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.hub.HubPages.Added;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ModCommand.class)
public final class HubPagesCommand implements ModCommand {

    private final HubPages pages;
    private final HubExtensions extensions;
    private final SettingPermissionPolicy policy;
    private final Texts texts;

    public HubPagesCommand(HubPages pages, HubExtensions extensions, SettingPermissionPolicy policy, Texts texts) {
        this.pages = pages;
        this.extensions = extensions;
        this.policy = policy;
        this.texts = texts;
    }

    @Override
    public CommandSpec spec() {
        return CommandSpec.named("cc-hub-pages")
                .description("List the pages that mods add to the hub, and what mods add to other pages");
    }

    @Override
    public Result<Reply> execute(CommandContext context) {
        Optional<PlayerId> who = context.sender().player().map(PlayerInfo::id);
        if (!mayManage(policy, who)) {
            return forbidden();
        }
        Translator tr = texts.forSender(context.sender());
        List<String> lines = new ArrayList<>();
        pages.sorted().forEach(added -> lines.add("- " + line(pages, added, tr)));
        if (lines.isEmpty()) {
            lines.add(tr.t("controlcore.hub.no_pages"));
        }
        List<HubExtension> additions = extensions.all();
        if (!additions.isEmpty()) {
            lines.add(tr.t("controlcore.hub.extensions") + ":");
            additions.forEach(extension -> lines.add("- "
                    + tr.t("controlcore.hub.list.extension", "extension", extension.id(), "page", extension.pageId())
                    + (extensions.isEnabled(extension.id()) ? "" : ", " + tr.t("controlcore.hub.list.off"))));
        }
        return Result.success(Reply.of(String.join("\n", lines)));
    }

    static boolean mayManage(SettingPermissionPolicy policy, Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Hub.Forbidden",
                Text.key("controlcore.errors.hub.forbidden", "Only admins can manage the pages of the hub.")));
    }

    static String line(HubPages pages, Added added, Translator tr) {
        String id = added.page().id();
        String line = tr.t(
                "controlcore.hub.list.page",
                "page",
                id,
                "name",
                tr.translate(added.page().name()),
                "mod",
                tr.translate(pages.nameOf(added.modId())),
                "order",
                pages.orderOf(added));
        if (!pages.isEnabled(id)) {
            line += ", " + tr.t("controlcore.hub.list.off");
        }
        return pages.isPinned(id) ? line + ", " + tr.t("controlcore.hub.list.pinned") : line;
    }
}
