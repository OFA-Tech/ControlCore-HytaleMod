package net.ofatech.controlcore.application.settings;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.SettingsCheckApi;
import net.ofatech.controlcore.api.SettingsIssue;
import net.ofatech.controlcore.application.saves.SaveAdmin;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(SettingsCheckApi.class)
public final class SettingsCheckApiService implements SettingsCheckApi {

    private final SettingsCheck check;
    private final SaveAdmin saves;
    private final Optional<PlayerId> as;

    public SettingsCheckApiService(SettingsCheck check, SaveAdmin saves) {
        this(check, saves, Optional.empty());
    }

    private SettingsCheckApiService(SettingsCheck check, SaveAdmin saves, Optional<PlayerId> as) {
        this.check = check;
        this.saves = saves;
        this.as = as;
    }

    @Override
    public SettingsCheckApi actingFor(PlayerId player) {
        Objects.requireNonNull(player, "player");
        return new SettingsCheckApiService(check, saves, Optional.of(player));
    }

    @Override
    public CompletableFuture<Result<List<SettingsIssue>>> check() {
        if (!saves.mayManage(as)) {
            return CompletableFuture.completedFuture(forbidden());
        }
        return check.checkLater()
                .thenApply(found -> !saves.mayManage(as)
                        ? forbidden()
                        : Result.success(found.issues().stream()
                                .map(issue -> new SettingsIssue(
                                        issue.file().fileName(),
                                        issue.line(),
                                        issue.key(),
                                        issue.duplicate()
                                                ? SettingsIssue.Kind.DUPLICATE_KEY
                                                : issue.wholeFile()
                                                        ? SettingsIssue.Kind.UNREADABLE_FILE
                                                        : issue.unknownKey()
                                                                ? SettingsIssue.Kind.UNKNOWN_KEY
                                                                : SettingsIssue.Kind.WRONG_VALUE,
                                        issue.suggestion()))
                                .toList()));
    }

    private static Result<List<SettingsIssue>> forbidden() {
        return Result.failure(Error.forbidden(
                "Settings.Forbidden",
                Text.key("controlcore.errors.settings.check_forbidden", "Only admins can check the settings files.")));
    }
}
