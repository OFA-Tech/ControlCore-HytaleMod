package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

/** A set of colours and sprites for ControlCore's pages; every look has its own copy of each layout. */
public record Look(String folder) {

    public static final Look SLATE = new Look("Slate");

    public String layout(String name) {
        return "Pages/ControlCore/Looks/" + folder + "/" + name;
    }

    public String kit() {
        return layout("Kit.ui");
    }
}
