package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ClaimsApi.class)
public final class ClaimsApiService implements ClaimsApi {

    private final ClaimService claims;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public ClaimsApiService(ClaimService claims, PlayerDirectory directory) {
        this(claims, directory, ApiActor.MOD);
    }

    private ClaimsApiService(ClaimService claims, PlayerDirectory directory, ApiActor actor) {
        this.claims = claims;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public ClaimsApi actingFor(PlayerId player) {
        return new ClaimsApiService(claims, directory, ApiActor.of(player, directory));
    }

    @Override
    public List<Claim> all() {
        return claims.all(actor.who());
    }

    @Override
    public List<Claim> of(PlayerId owner) {
        return claims.of(owner, actor.who());
    }

    @Override
    public Optional<Claim> find(String claimId) {
        return claims.find(claimId, actor.who());
    }

    @Override
    public Optional<ClaimInfo> at(String world, int blockX, int blockZ) {
        return claims.at(ChunkSpot.ofBlock(world, blockX, blockZ), actor.who());
    }

    @Override
    public boolean mayBuild(PlayerId player, String world, int blockX, int blockZ) {
        return claims.may(player, ChunkSpot.ofBlock(world, blockX, blockZ), Trust.BUILD, actor.who());
    }

    @Override
    public boolean mayBuildWithoutAdminMode(PlayerId player, String world, int blockX, int blockZ) {
        return claims.mayBuildWithoutAdminMode(player, ChunkSpot.ofBlock(world, blockX, blockZ), actor.who());
    }

    @Override
    public boolean mayUse(PlayerId player, String world, int blockX, int blockZ) {
        return claims.may(player, ChunkSpot.ofBlock(world, blockX, blockZ), Trust.USE, actor.who());
    }

    @Override
    public boolean mayUseWithoutTrust(PlayerId player, String world, int blockX, int blockZ) {
        return claims.mayUseWithoutTrust(player, ChunkSpot.ofBlock(world, blockX, blockZ), actor.who());
    }

    @Override
    public Result<Claim> create(PlayerId owner, String name, ChunkSpot first) {
        return actor.run(() -> claims.create(owner, name, first, actor.who()));
    }

    @Override
    public Result<Claim> createServer(String name, ChunkSpot first) {
        return actor.run(() -> claims.createServer(name, first, actor.who()));
    }

    @Override
    public Result<Claim> addChunk(String claimId, ChunkSpot chunk) {
        return actor.run(() -> claims.addChunk(claimId, chunk, actor.who()));
    }

    @Override
    public Result<Claim> removeChunk(String claimId, ChunkSpot chunk) {
        return actor.run(() -> claims.removeChunk(claimId, chunk, actor.who()));
    }

    @Override
    public Result<Claim> rename(String claimId, String name) {
        return actor.run(() -> claims.rename(claimId, name, actor.who()));
    }

    @Override
    public Result<Claim> trust(String claimId, PlayerId player, Trust trust) {
        return actor.run(() -> claims.trust(claimId, player, Optional.of(trust), actor.who()));
    }

    @Override
    public Result<Claim> untrust(String claimId, PlayerId player) {
        return actor.run(() -> claims.trust(claimId, player, Optional.empty(), actor.who()));
    }

    @Override
    public Result<Claim> setOpenToUse(String claimId, boolean open) {
        return actor.run(() -> claims.setOpenToUse(claimId, open, actor.who()));
    }

    @Override
    public Result<Claim> transfer(String claimId, PlayerId newOwner) {
        return actor.run(() -> claims.transfer(claimId, newOwner, actor.who()));
    }

    @Override
    public Result<Void> delete(String claimId) {
        return actor.run(() -> claims.delete(claimId, actor.who()));
    }

    @Override
    public int limit(PlayerId player) {
        return claims.limit(player, actor.who());
    }

    @Override
    public Result<Void> setLimit(PlayerId player, int chunks) {
        return actor.run(() -> claims.setLimit(player, Optional.of(chunks), actor.who()));
    }

    @Override
    public Result<Void> resetLimit(PlayerId player) {
        return actor.run(() -> claims.setLimit(player, Optional.empty(), actor.who()));
    }

    @Override
    public Result<Void> setAdminMode(PlayerId admin, boolean on) {
        return actor.run(() -> claims.setAdminMode(admin, on, actor.who()));
    }

    @Override
    public Optional<Problem> problem() {
        return claims.problem();
    }

    @Override
    public Result<Void> acceptWhatIsLeft() {
        return actor.run(() -> claims.acceptWhatIsLeft(actor.who()));
    }
}
