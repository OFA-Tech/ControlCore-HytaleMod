package net.ofatech.controlcore.application.settings;

import java.util.Optional;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;

/** An editor that can be shut as a whole to its viewer, which then has to be told why it shows nothing. */
public interface GatedSettingsEditor extends SettingsEditor, LayeredEditor {

    Optional<Text> closed();
}
