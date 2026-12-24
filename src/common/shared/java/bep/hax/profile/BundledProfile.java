package bep.hax.profile;

import bep.hax.Bep;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent.Pre;
import meteordevelopment.meteorclient.systems.profiles.Profile;
import meteordevelopment.meteorclient.systems.profiles.Profiles;
import meteordevelopment.orbit.EventHandler;

public class BundledProfile {
    public static final String PROFILE_NAME = "BepHax 2b2t";
    private static final String RESOURCE_DIR = "/assets/bephax/profile/";
    private static final String[] FILES = new String[]{"modules.nbt", "hud.nbt"};
    private static final Set<String> SUPERSEDED = Set.of(
        "164cd2ed95bfe9deaf43f4e56f170e12a91c5667fd8808f44c094e34fdd18d7f",
        "97e41432ab53dce3dd234fc41f90bcc4c26aa27df6a2126505c4b6fc127309cc",
        "5e009fb053612ec642525afc7bdf22275f1c8da6c6bbb026ccb0ef1b4dc3821c",
        "c450f0d30b3553f7d9da6e4df29e857ce10bdc643d90a569912a040c363fab5b",
        "fcd7b8ac45f0fd6834677b553bd92f98910ca8573c67f0def7be2214b5475c05",
        "98b2f93a7ff7bdd0b1e86eab95ba878f02661fe6013083c6a12122619f47f33e",
        "509559ce241d1a6a3aed4906b6ded29aff7d5571c7d02b738b4fb0c14ad401ab"
    );
    private static BundledProfile INSTANCE;
    private boolean done;

    public BundledProfile() {
    }

    public static void init() {
        if (INSTANCE == null) {
            INSTANCE = new BundledProfile();
            MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        }
    }

    @EventHandler
    private void onTick(Pre event) {
        if (!this.done) {
            this.done = true;
            MeteorClient.EVENT_BUS.unsubscribe(this);

            try {
                this.install();
            } catch (Exception installError) {
                Bep.LOG.error("Failed to install bundled profile", installError);
            }
        }
    }

    private void install() throws IOException {
        File folder = new File(Profiles.FOLDER, "BepHax 2b2t");
        folder.mkdirs();

        for (String file : FILES) {
            this.extract("/assets/bephax/profile/" + file, new File(folder, file));
        }

        if (Profiles.get().get("BepHax 2b2t") == null) {
            Profile profile = new Profile();
            profile.name.set("BepHax 2b2t");
            profile.modules.set(true);
            profile.hud.set(true);
            profile.macros.set(false);
            profile.waypoints.set(false);
            Profiles.get().getAll().add(profile);
            Profiles.get().save();
            Bep.LOG.info("Registered bundled profile '{}'", "BepHax 2b2t");
        }
    }

    private void extract(String resource, File dest) throws IOException {
        byte[] bundled;
        try (InputStream in = BundledProfile.class.getResourceAsStream(resource)) {
            if (in == null) {
                Bep.LOG.error("Missing bundled profile resource {}", resource);
                return;
            }

            bundled = in.readAllBytes();
        }

        if (dest.exists()) {
            byte[] current = Files.readAllBytes(dest.toPath());
            if (Arrays.equals(current, bundled)) {
                return;
            }

            if (!SUPERSEDED.contains(sha256(current))) {
                Bep.LOG.info("Bundled profile file {} was modified by the user, leaving it", dest.getName());
                return;
            }

            Bep.LOG.info("Refreshing bundled profile file {}", dest.getName());
        }

        Files.write(dest.toPath(), bundled);
    }

    private static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException algorithmError) {
            throw new IllegalStateException(algorithmError);
        }
    }
}
