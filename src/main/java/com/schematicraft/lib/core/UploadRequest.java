package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.nio.file.Path;
import java.util.List;

public record UploadRequest(String buildId, String title, String description,
                            @Nullable String bundleId, List<Path> images) {}
