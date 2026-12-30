package dev.primordia.phonepack;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.List;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import org.slf4j.Logger;

/** NeoForge asks this for mods while it starts, before it has loaded any: time enough to fetch the newest ones. */
public final class PhoneModLocator implements IModFileCandidateLocator {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String BUILDS = "https://raw.githubusercontent.com/fishmasterer/primordia-builds/main/";

    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        Path folder = FMLPaths.GAMEDIR.get().resolve("primordia-updates");
        // The property is for trying the updater against a pretend builds repository.
        String from = System.getProperty("primordia.phonePack.from", BUILDS);
        List<Path> mods = new Updater(from, folder, 10_000, line -> LOG.info("Primordia updater: {}", line)).update();
        if (mods.isEmpty()) {
            pipeline.addIssue(ModLoadingIssue.error("Primordia could not be downloaded. Check that this phone is online, then start the game again."));
        }
        for (Path mod : mods) pipeline.addPath(mod, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
    }

    @Override
    public String toString() { return "Primordia updater"; }
}
