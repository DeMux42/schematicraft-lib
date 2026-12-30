package com.schematicraft.lib.client.gui;

public final class Words {
    public static final String RETRY = "Retry";
    public static final String SELECT_FIRST = "Select a schematic first";
    public static final String UNAVAILABLE = "Unavailable";
    public static final String SETUP_HELP = "Click for setup help";
    public static final String TARGET_CHANGED = "Target changed. Reopen the library.";
    public static final String DOWNLOAD_FAILED = "Download failed.";
    public static final String PALETTES_FAILED = "Could not load palettes.";
    public static final String BUNDLE_REFRESH_FAILED = "Bundle created. Refresh failed.";
    public static final String CHOOSE_BUILD = "Choose a build";
    public static final String CHOOSE_BUNDLE = "Choose a bundle";
    public static final String BUILD_UNAVAILABLE =
            "Build unavailable. Your draft is saved for this session.";
    public static final String DISCARD_QUESTION = "Discard this draft?";
    public static final String KEEP_DRAFT = "Keep draft";
    public static final String DISCARD = "Discard";
    public static final String RESUME_UPLOAD = "Resume upload";
    public static final String NO_UPLOAD_SOURCE =
            "No upload source in this editor context";
    public static final String UPLOAD_FAILED = "Upload failed.";
    public static final String UPLOADED = "Uploaded: ";
    public static final String DUPLICATE = "Already in your library: ";
    public static final String BUNDLE_MISSED = "Uploaded without the selected bundle.";
    public static final String TAKE_SCREENSHOTS = "Take screenshots";
    public static final String CAMERA_SHORTCUT = "Ctrl+K";
    public static final String CAMERA_CLOSED = "Camera closed. Resume upload to continue.";
    public static final String CAPTURE_FAILED = "Could not save screenshot.";
    public static final String REMOVE_SCREENSHOT = "Remove screenshot";
    public static final String UNREADABLE_SCREENSHOT =
            "Remove the unreadable screenshot and try again.";

    public static final String SEARCH_HINT = "Search public schematics";
    public static final String LIBRARY_SEARCH_HINT = "Search your library";
    public static final String SEARCH_FAILED = "Search failed.";
    public static final String LIBRARY_FAILED = "Could not load your library.";
    public static final String ADD_SCREENSHOTS = "Add screenshots";
    public static final String MORE_BUNDLES = "More bundles";
    public static final String API_KEY = "API key";
    public static final String CHANGE_API_KEY = "Change your API key";
    public static final String ADD_FAILED = "Could not add screenshots.";

    private Words() {}

    public static String screenshotsAdded(int count) {
        return count == 1 ? "Added 1 screenshot." : "Added " + count + " screenshots.";
    }

    public static String mappings(int count) {
        return count + (count == 1 ? " mapping" : " mappings");
    }

    public static String selectedBuild(String title, int position, int total) {
        return title + ", " + position + " of " + total;
    }
}
