package dev.primordia.phonepack;

import com.mojang.logging.LogUtils;
import java.nio.file.Path;
import java.util.List;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.fml.loading.progress.StartupNotificationManager;
import net.neoforged.neoforgespi.ILaunchContext;
import net.neoforged.neoforgespi.locating.IDiscoveryPipeline;
import net.neoforged.neoforgespi.locating.IModFileCandidateLocator;
import net.neoforged.neoforgespi.locating.IncompatibleFileReporting;
import net.neoforged.neoforgespi.locating.ModFileDiscoveryAttributes;
import org.slf4j.Logger;

/** NeoForge asks this for mods while it starts, before it has loaded any: time enough to fetch the newest ones. */
public class PhoneModLocator implements IModFileCandidateLocator {
    private static final Logger LOG = LogUtils.getLogger();
    private static final String BUILDS = "https://raw.githubusercontent.com/fishmasterer/primordia-builds/main/";
    private static final String RELEASES = "https://github.com/fishmasterer/primordia-builds/releases/download/";

    private final boolean extras;

    public PhoneModLocator() { this(true); }

    PhoneModLocator(boolean extras) { this.extras = extras; }

    @Override
    public void findCandidates(ILaunchContext context, IDiscoveryPipeline pipeline) {
        Path folder = FMLPaths.GAMEDIR.get().resolve("primordia-updates");
        // The property is for trying the updater against a pretend builds repository.
        String from = System.getProperty("primordia.phonePack.from", BUILDS);
        String releases = System.getProperty("primordia.phonePack.releases", RELEASES);
        List<Path> mods = new Updater(from, releases, extras, folder, 10_000, line -> {
            LOG.info("Primordia updater: {}", line);
            StartupNotificationManager.addModMessage("Primordia: " + line);
        }).update();
        if (mods.isEmpty()) {
            pipeline.addIssue(ModLoadingIssue.error("Primordia could not be downloaded. Check that you are online, then start the game again."));
        }
        for (Path mod : mods) pipeline.addPath(mod, ModFileDiscoveryAttributes.DEFAULT, IncompatibleFileReporting.ERROR);
    }

    @Override
    public String toString() { return "Primordia updater"; }
}
