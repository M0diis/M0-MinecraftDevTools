package me.m0dii.platform.network;

import me.m0dii.platform.Services;
import me.m0dii.platform.services.NetworkService;

final class NetworkServices {
    static final NetworkService NETWORK = Services.load(NetworkService.class);

    private NetworkServices() {
    }
}
