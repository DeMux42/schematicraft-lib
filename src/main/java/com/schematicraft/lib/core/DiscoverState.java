package com.schematicraft.lib.core;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class DiscoverState {
    private static final DiscoverState INSTANCE = new DiscoverState();

    public static DiscoverState get() { return INSTANCE; }

    private DiscoverState() {}

    private final List<SchematicEntry> results = new ArrayList<>();

    private String query = "";

    private int page = 0;
    private int requestedPage = 1;
    private boolean hasMore = false;
    private int total = 0;

    private boolean loading = false;
    private String error = null;

    private boolean loaded = false;

    private long ticket = 0;
    private long revision = 0;

    public List<SchematicEntry> getResults() {
        return Collections.unmodifiableList(results);
    }

    public String getQuery() { return query; }
    public int getPage() { return page; }
    public int getRequestedPage() { return requestedPage; }
    public boolean hasMore() { return hasMore; }
    public int getTotal() { return total; }
    public boolean isLoading() { return loading; }
    @Nullable public String getError() { return error; }
    public boolean isLoaded() { return loaded; }
    public boolean isEmpty() { return results.isEmpty(); }
    public long revision() { return revision; }

    public boolean needsLoad() { return !loaded && !loading && error == null; }

    public boolean canLoadMore() { return !loading && error == null && hasMore; }

    public long beginFetch(String query, int page) {
        loading = true;
        error = null;
        requestedPage = page;
        if (page <= 1) {
            results.clear();
            this.query = query;
            loaded = false;
            hasMore = false;
        }
        revision++;
        return ++ticket;
    }

    public boolean addPage(long fetchTicket, List<SchematicEntry> pageResults, int page,
                           boolean hasMore, int total) {
        if (fetchTicket != ticket) return false;
        results.addAll(pageResults);
        this.page = page;
        this.hasMore = hasMore;
        this.total = total;
        loading = false;
        loaded = true;
        error = null;
        revision++;
        return true;
    }

    public boolean setError(long fetchTicket, String message) {
        if (fetchTicket != ticket) return false;
        error = message;
        loading = false;
        loaded = true;
        revision++;
        return true;
    }

    public void reset() {
        ticket++;
        revision++;
        results.clear();
        query = "";
        page = 0;
        requestedPage = 1;
        hasMore = false;
        total = 0;
        loading = false;
        loaded = false;
        error = null;
    }
}
