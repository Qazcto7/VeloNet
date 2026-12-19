package io.github.qazcto7.velonet.mod.shared;

import com.velocitypowered.natives.compression.JavaVelocityCompressor;
import com.velocitypowered.natives.util.Natives;
import io.github.qazcto7.velonet.mod.shared.network.compression.VeloNetCompressDecoder;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VeloNetSharedInitializer implements ModInitializer {
    private static final Logger LOGGER = LoggerFactory.getLogger("VeloNet");

    @Override
    public void onInitialize() {
        FabricLoader loader = FabricLoader.getInstance();
        String compVariant = Natives.compress.getLoadedVariant();
        String compType = Natives.compress.get() == JavaVelocityCompressor.FACTORY ? "JVM zlib" : "Native libdeflate";
        String cipherMode = Boolean.getBoolean("velonet.disable-cipher-opt")
                ? "Vanilla CipherBase (disabled via -Dvelonet.disable-cipher-opt)"
                : "Zero-copy direct CipherBase (MC 26.4 SessionKeys / JVM AES-NI)";
        int maxPacketMiB = VeloNetCompressDecoder.getMaxUncompressedCap() / (1024 * 1024);
        String maxOrder = System.getProperty("io.netty.allocator.maxOrder", "default");

        String mcVersion = loader.getModContainer("minecraft")
                .map(container -> container.getMetadata().getVersion().getFriendlyString())
                .orElse("unknown");

        List<String> companions = new ArrayList<>(6);
        appendIfLoaded(loader, companions, "viafabricplus", "ViaFabricPlus");
        appendIfLoaded(loader, companions, "eunomia", "Eunomia");
        appendIfLoaded(loader, companions, "packetfixer", "PacketFixer");
        appendIfLoaded(loader, companions, "hyperboost", "HyperBoost");
        appendIfLoaded(loader, companions, "commonnetworking", "CommonNetworking");
        if (!appendIfLoaded(loader, companions, "e4mc_minecraft", "e4mc")) {
            appendIfLoaded(loader, companions, "e4mc", "e4mc");
        }

        String compatSummary = companions.isEmpty() ? "none" : String.join(", ", companions);
        LOGGER.info(
                "VeloNet initialized ({} / MC {}): compression [{} / {}], encryption [{}], maxPacket={} MiB, nettyMaxOrder={}, compat=[{}]",
                loader.getEnvironmentType(),
                mcVersion,
                compVariant,
                compType,
                cipherMode,
                maxPacketMiB,
                maxOrder,
                compatSummary
        );
    }

    private static boolean appendIfLoaded(FabricLoader loader, List<String> out, String modId, String displayName) {
        return loader.getModContainer(modId).map(container -> {
            out.add(displayName + " " + container.getMetadata().getVersion().getFriendlyString());
            return true;
        }).orElse(false);
    }
}
