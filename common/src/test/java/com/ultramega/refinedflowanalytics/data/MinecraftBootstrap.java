package com.ultramega.refinedflowanalytics.data;

import com.refinedmods.refinedstorage.common.api.RefinedStorageApi;
import com.refinedmods.refinedstorage.common.api.RefinedStorageApiProxy;
import com.refinedmods.refinedstorage.common.api.support.resource.ResourceType;
import com.refinedmods.refinedstorage.common.support.registry.PlatformRegistryImpl;
import com.refinedmods.refinedstorage.common.support.resource.ResourceTypes;

import java.lang.reflect.Proxy;

import net.minecraft.SharedConstants;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.Bootstrap;

final class MinecraftBootstrap {
    static {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        final PlatformRegistryImpl<ResourceType> types = new PlatformRegistryImpl<>();
        types.register(ResourceLocation.fromNamespaceAndPath("refinedstorage", "item"), ResourceTypes.ITEM);
        types.register(ResourceLocation.fromNamespaceAndPath("refinedstorage", "fluid"), ResourceTypes.FLUID);
        final RefinedStorageApi api = (RefinedStorageApi) Proxy.newProxyInstance(RefinedStorageApi.class.getClassLoader(),
            new Class<?>[]{RefinedStorageApi.class}, (proxy, method, args) -> {
                if ("getResourceTypeRegistry".equals(method.getName())) {
                    return types;
                }
                throw new UnsupportedOperationException(method.getName());
            });
        ((RefinedStorageApiProxy) RefinedStorageApi.INSTANCE).setDelegate(api);
    }

    private MinecraftBootstrap() {
    }

    static void run() {
    }
}
