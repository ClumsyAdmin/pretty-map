package com.minecraftcitiesnetwork.prettymap.web;

import java.nio.file.Path;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Where the map can be opened.
 *
 * @param host        the address of this computer to listen on, 0.0.0.0 for all it has
 * @param port        0 takes any that is free
 * @param certificate null for plain http
 */
public record WebAddress(@NotNull String host, int port, @Nullable Certificate certificate) {

    /**
     * A certificate for https as the usual tools write it.
     *
     * @param chain the certificate and those it rests on, as PEM
     * @param key   its private key, as PEM
     */
    public record Certificate(@NotNull Path chain, @NotNull Path key) {
    }

    /** Tells the owner of the server what to type into a browser. */
    public @NotNull String toOpen() {
        boolean isEverywhere = this.host.equals("0.0.0.0");
        String here = (this.certificate == null ? "http" : "https") + "://" + (isEverywhere ? "localhost" : this.host) + ":" + this.port + "/";
        return "The map is open at " + here + (isEverywhere ? " on this computer. From elsewhere, use the address of your server"
                + " instead of localhost. Its firewall or your host has to let port " + this.port + " through." : "");
    }

    @Override
    public @NotNull String toString() {
        return (this.certificate == null ? "http" : "https") + " on " + this.host + ", port " + this.port;
    }
}
