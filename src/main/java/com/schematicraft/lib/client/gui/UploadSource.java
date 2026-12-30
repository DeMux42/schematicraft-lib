package com.schematicraft.lib.client.gui;

import com.schematicraft.lib.core.UploadOutcome;
import com.schematicraft.lib.core.UploadRequest;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface UploadSource {
    record Candidate(String id, String label, @Nullable String detail) {}

    String displayName();

    default ItemStack icon() { return ItemStack.EMPTY; }

    List<Candidate> listCandidates();

    String emptyHint();

    default boolean isReady() { return !listCandidates().isEmpty(); }

    @Nullable
    default String preferredCandidateId() {
        List<Candidate> candidates = listCandidates();
        return candidates.size() == 1 ? candidates.get(0).id() : null;
    }

    default boolean stillUploadable(String candidateId) {
        return listCandidates().stream().anyMatch(c -> c.id().equals(candidateId));
    }

    CompletableFuture<UploadOutcome> submit(UploadRequest request);
}
