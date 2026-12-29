package net.ofatech.controlcore.application.hub;

import java.util.List;
import net.ofatech.controlcore.api.ThemesApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.MenuColors;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.result.Result;

/** Looks with one player's rights. */
record ActingThemes(ThemeService themes, Acting who) implements ThemesApi {

    @Override
    public ThemesApi actingFor(PlayerId player) {
        return themes.actingFor(player);
    }

    @Override
    public Result<Void> register(String modId, Theme theme) {
        return who.admin()
                ? who.run(() -> themes.register(modId, theme))
                : ActingPlayers.forbidden("Themes", ActingPlayers.ADMINS);
    }

    @Override
    public void unregister(String id) {
        if (who.admin()) {
            who.act(() -> themes.unregister(id));
        }
    }

    @Override
    public List<Theme> all() {
        return themes.all();
    }

    @Override
    public Theme of(PlayerId player) {
        return themes.of(player);
    }

    @Override
    public MenuColors colors(PlayerId player) {
        return themes.colors(player);
    }

    @Override
    public Result<Void> choose(PlayerId player, String id) {
        return who.own(player)
                ? who.run(() -> themes.choose(player, id))
                : ActingPlayers.forbidden("Themes", ActingPlayers.OWN);
    }

    @Override
    public Theme serverDefault() {
        return themes.serverDefault();
    }

    @Override
    public Result<Void> setServerDefault(String id) {
        return who.admin()
                ? who.run(() -> themes.setServerDefault(id))
                : ActingPlayers.forbidden("Themes", ActingPlayers.ADMINS);
    }
}
