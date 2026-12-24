package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.nio.file.Path;
import java.util.List;
import net.ofatech.controlcore.api.DamagedSave;
import net.ofatech.controlcore.api.ProtectedSave;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveCopy;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.api.SavesApi;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.saves.SaveAdmin;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(SavesApi.class)
public final class SavesApiService implements SavesApi {

    private final SavesService saves;
    private final SaveAdmin admin;
    private final Texts texts;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public SavesApiService(SavesService saves, SaveAdmin admin, Texts texts, PlayerDirectory directory) {
        this(saves, admin, texts, directory, ApiActor.MOD);
    }

    private SavesApiService(
            SavesService saves, SaveAdmin admin, Texts texts, PlayerDirectory directory, ApiActor actor) {
        this.saves = saves;
        this.admin = admin;
        this.texts = texts;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public SavesApi actingFor(PlayerId player) {
        return new SavesApiService(saves, admin, texts, directory, ApiActor.of(player, directory));
    }

    @Override
    public Save file(String modId, Path file, SaveFormat format) {
        return saves.file(modId, file, format);
    }

    @Override
    public Save player(PlayerId player, String modId, String key, SaveFormat format) {
        return saves.player(player, modId, key, format);
    }

    @Override
    public List<ProtectedSave> protectedSaves() {
        return admin.protectedSaves(actor.who());
    }

    @Override
    public List<DamagedSave> damagedSaves() {
        return admin.damagedSaves(actor.who());
    }

    @Override
    public List<SaveCopy> copies() {
        return admin.copies(actor.who());
    }

    @Override
    public Result<String> deleteCopy(String id) {
        return actor.run(() -> admin.deleteCopy(id, actor.who(), texts.forPlayer(actor.who())));
    }
}
