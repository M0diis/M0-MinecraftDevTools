package me.m0dii.platform.client;

import me.m0dii.platform.Services;
import me.m0dii.platform.services.ClientService;

final class ClientServices {
    static final ClientService CLIENT = Services.load(ClientService.class);

    private ClientServices() {
    }
}
