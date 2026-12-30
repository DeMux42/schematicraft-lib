package com.schematicraft.lib.client.gui;

import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

public interface UploadSource {
    record Candidate(String id, String label, @Nullable String detail) {}

    String displayName();

    default ItemStack icon() { return ItemStack.EMPTY; }

    List<Candidate> listCandidates();

    String emptyHint();

    default boolean isReady() { return !listCandidates().isEmpty(); }

    CompletableFuture<Boolean> upload(String candidateId, String title,
                                      String description, @Nullable String bundleId,
                                      List<Path> images);
}
