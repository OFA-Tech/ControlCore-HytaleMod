package net.ofatech.controlcore.fakes;

import java.nio.ByteBuffer;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.ports.game.AvatarPictures;

public final class FakeAvatarPictures implements AvatarPictures {

    public final List<String> asked = new CopyOnWriteArrayList<>();
    public final List<String> sent = new CopyOnWriteArrayList<>();
    public byte[] answer;
    public byte[] lastSent;

    public static byte[] png(int width, int height) {
        return ByteBuffer.allocate(24)
                .putLong(0x89504E470D0A1A0AL)
                .putInt(13)
                .put(new byte[] {'I', 'H', 'D', 'R'})
                .putInt(width)
                .putInt(height)
                .array();
    }

    @Override
    public Optional<byte[]> download(String name, AvatarRequest.Shot shot, int degrees, int pixels) {
        asked.add(name + " " + shot + " " + degrees + " " + pixels);
        return Optional.ofNullable(answer == null ? png(pixels, pixels) : answer);
    }

    @Override
    public Optional<byte[]> recolour(byte[] png, AvatarRequest.Look look) {
        return net.ofatech.controlcore.infrastructure.platforms.hytale.avatar.Recolour.apply(png, look);
    }

    @Override
    public void send(PlayerId viewer, String texturePath, byte[] png) {
        lastSent = png;
        sent.add(viewer.value() + " " + texturePath);
    }
}
