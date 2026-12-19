package bep.hax.util.prox.emote;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.util.Identifier;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelPart;

public final class EmotePropModels {
    private static final Identifier TEXTURE = Identifier.of("bephax", "textures/emote/props.png");
    private static final String ROOT = "prop";
    private static final int WHITE = 0;
    private static final int TAN = 16;
    private static final int EMBER = 32;
    private static final int ASH = 48;
    private static final int PAPER = 0;
    private static final int TWIST = 16;
    private static final int GLASS = 32;
    private static final int WATER = 48;
    private static final int BOWL = 0;
    private static final int WEED = 16;
    private static final int GLASS_DARK = 32;
    private static final int COCOA = 48;
    private static final int RED = 0;
    private static final int PINK = 16;
    private static final int GOLD = 32;
    private static final int ROW0 = 0;
    private static final int ROW1 = 16;
    private static final int ROW2 = 32;
    private static final int ROW3 = 48;
    private static final int ATLAS_WIDTH = 64;
    private static final int ATLAS_HEIGHT = 128;
    private static final int WIDE_ROW0 = 64;
    private static final int[][] GIFT_RIBBON = new int[][]{{32, 48}, {0, 48}, {0, 0}, {32, 48}, {0, 48}, {0, 48}, {0, 0}, {32, 48}};
    private static final float HEART_CELL = 0.45F;
    private static final float HEART_DEPTH = 0.7F;
    private static final Map<EmotePropKind, ModelPart[]> PARTS = new EnumMap<>(EmotePropKind.class);

    private EmotePropModels() {
    }

    public static RenderLayer renderLayer() {
        return RenderLayer.getEntityTranslucent(TEXTURE);
    }

    public static ModelPart get(EmotePropKind kind, boolean lit, int skin) {
        ModelPart[] variants = PARTS.computeIfAbsent(kind, k -> {
            ModelPart[] built = new ModelPart[2 * k.skins];

            for (int i = 0; i < built.length; i++) {
                built[i] = build(k, i >= k.skins, i % k.skins);
            }

            return built;
        });
        return variants[(lit ? kind.skins : 0) + Math.floorMod(Math.max(skin, 0), kind.skins)];
    }

    private static ModelPart build(EmotePropKind kind, boolean lit, int skin) {
        ModelData mesh = new ModelData();
        ModelPartData root = mesh.getRoot();
        switch (kind) {
            case CIGARETTE:
                cigarette(root, lit);
                break;
            case JOINT:
                joint(root, lit);
                break;
            case BONG:
                bong(root, lit);
                break;
            case HEART:
                heart(root);
                break;
            case MUG:
                mug(root);
                break;
            case BELL:
                bell(root);
                break;
            case GIFT:
                gift(root, skin);
        }

        return TexturedModelData.of(mesh, 64, 128).createModel().getChild("prop");
    }

    private static void mug(ModelPartData root) {
        ModelPartBuilder cubes = ModelPartBuilder.create()
            .uv(0, 48)
            .cuboid(-1.5F, -1.7F, -1.5F, 3.0F, 3.4F, 3.0F)
            .uv(0, 0)
            .cuboid(-1.6F, -1.1F, -1.6F, 3.2F, 0.6F, 3.2F)
            .uv(48, 32)
            .cuboid(-1.2F, -1.76F, -1.2F, 2.4F, 0.2F, 2.4F)
            .uv(0, 48)
            .cuboid(-2.5F, -1.0F, -0.3F, 1.0F, 0.5F, 0.6F)
            .uv(0, 48)
            .cuboid(-2.5F, -0.5F, -0.3F, 0.5F, 1.0F, 0.6F)
            .uv(0, 48)
            .cuboid(-2.5F, 0.5F, -0.3F, 1.0F, 0.5F, 0.6F);
        root.addChild("prop", cubes, ModelTransform.NONE);
    }

    private static void bell(ModelPartData root) {
        ModelPartBuilder cubes = ModelPartBuilder.create()
            .uv(48, 32)
            .cuboid(-0.3F, -0.5F, -0.3F, 0.6F, 3.1F, 0.6F)
            .uv(32, 48)
            .cuboid(-0.7F, 2.6F, -0.7F, 1.4F, 0.6F, 1.4F)
            .uv(32, 48)
            .cuboid(-1.1F, 3.2F, -1.1F, 2.2F, 1.4F, 2.2F)
            .uv(32, 48)
            .cuboid(-1.4F, 4.6F, -1.4F, 2.8F, 0.5F, 2.8F)
            .uv(48, 0)
            .cuboid(-0.3F, 5.1F, -0.3F, 0.6F, 0.5F, 0.6F);
        root.addChild("prop", cubes, ModelTransform.NONE);
    }

    private static void gift(ModelPartData root, int skin) {
        int boxU = skin % 2 * 32;
        int boxV = 64 + skin / 2 * 16;
        int ribbonU = GIFT_RIBBON[skin][0];
        int ribbonV = GIFT_RIBBON[skin][1];
        ModelPartBuilder cubes = ModelPartBuilder.create()
            .uv(boxU, boxV)
            .cuboid(-2.5F, -2.25F, -2.5F, 5.0F, 4.5F, 5.0F)
            .uv(boxU, boxV)
            .cuboid(-2.75F, -2.75F, -2.75F, 5.5F, 1.3F, 5.5F)
            .uv(ribbonU, ribbonV)
            .cuboid(-0.5F, -2.85F, -2.85F, 1.0F, 5.25F, 5.7F)
            .uv(ribbonU, ribbonV)
            .cuboid(-2.85F, -2.85F, -0.5F, 5.7F, 5.25F, 1.0F)
            .uv(ribbonU, ribbonV)
            .cuboid(-1.7F, -3.9F, -0.5F, 1.4F, 1.1F, 1.0F)
            .uv(ribbonU, ribbonV)
            .cuboid(0.3F, -3.9F, -0.5F, 1.4F, 1.1F, 1.0F)
            .uv(ribbonU, ribbonV)
            .cuboid(-0.4F, -3.5F, -0.6F, 0.8F, 0.7F, 1.2F);
        root.addChild("prop", cubes, ModelTransform.NONE);
    }

    private static void cigarette(ModelPartData root, boolean lit) {
        ModelPartBuilder cubes = ModelPartBuilder.create().uv(16, 0).cuboid(-0.3F, -0.3F, 0.3F, 0.6F, 0.6F, 0.8F);
        if (lit) {
            cubes.uv(0, 0)
                .cuboid(-0.3F, -0.3F, -2.1F, 0.6F, 0.6F, 2.4F)
                .uv(48, 0)
                .cuboid(-0.28F, -0.28F, -2.4F, 0.56F, 0.56F, 0.3F)
                .uv(32, 0)
                .cuboid(-0.24F, -0.24F, -2.7F, 0.48F, 0.48F, 0.3F);
        } else {
            cubes.uv(0, 0).cuboid(-0.3F, -0.3F, -2.4F, 0.6F, 0.6F, 2.7F);
        }

        root.addChild("prop", cubes, ModelTransform.NONE);
    }

    private static void joint(ModelPartData root, boolean lit) {
        ModelPartBuilder cubes = ModelPartBuilder.create()
            .uv(16, 16)
            .cuboid(-0.25F, -0.25F, 0.4F, 0.5F, 0.5F, 0.9F)
            .uv(0, 16)
            .cuboid(-0.35F, -0.35F, -1.5F, 0.7F, 0.7F, 1.9F)
            .uv(0, 16)
            .cuboid(-0.42F, -0.42F, -2.3F, 0.84F, 0.84F, 0.8F);
        if (lit) {
            cubes.uv(48, 0)
                .cuboid(-0.36F, -0.36F, -2.55F, 0.72F, 0.72F, 0.3F)
                .uv(32, 0)
                .cuboid(-0.3F, -0.3F, -2.75F, 0.6F, 0.6F, 0.25F);
        } else {
            cubes.uv(16, 16).cuboid(-0.2F, -0.2F, -2.65F, 0.4F, 0.4F, 0.4F);
        }

        root.addChild("prop", cubes, ModelTransform.NONE);
    }

    private static void heart(ModelPartData root) {
        float u = 0.45F;
        float d = 0.7F;
        ModelPartBuilder cubes = ModelPartBuilder.create();
        cubes.uv(0, 48)
            .cuboid(-2.5F * u, -3.0F * u, -d / 2.0F, 2.0F * u, u, d)
            .uv(0, 48)
            .cuboid(0.5F * u, -3.0F * u, -d / 2.0F, 2.0F * u, u, d)
            .uv(0, 48)
            .cuboid(-3.5F * u, -2.0F * u, -d / 2.0F, 7.0F * u, 2.0F * u, d)
            .uv(0, 48)
            .cuboid(-2.5F * u, 0.0F, -d / 2.0F, 5.0F * u, u, d)
            .uv(0, 48)
            .cuboid(-1.5F * u, u, -d / 2.0F, 3.0F * u, u, d)
            .uv(0, 48)
            .cuboid(-0.5F * u, 2.0F * u, -d / 2.0F, u, u, d)
            .uv(16, 48)
            .cuboid(-2.5F * u, -2.0F * u, -d / 2.0F - 0.05F, u, u, 0.1F);
        root.addChild("prop", cubes, ModelTransform.NONE);
    }

    private static void bong(ModelPartData root, boolean lit) {
        ModelPartData bong = root.addChild(
            "prop",
            ModelPartBuilder.create()
                .uv(48, 16)
                .cuboid(-1.3F, 2.9F, -1.3F, 2.6F, 1.3F, 2.6F)
                .uv(32, 16)
                .cuboid(-0.7F, -6.0F, -0.7F, 1.4F, 8.0F, 1.4F)
                .uv(32, 16)
                .cuboid(-0.9F, -6.4F, -0.9F, 1.8F, 0.5F, 1.8F)
                .uv(32, 32)
                .cuboid(-1.6F, 2.0F, -1.6F, 3.2F, 2.4F, 3.2F),
            ModelTransform.NONE
        );
        float stemAngle = (float)Math.toRadians(35.0);
        bong.addChild(
            "stem",
            ModelPartBuilder.create().uv(32, 32).cuboid(-2.8F, -0.3F, -0.3F, 2.8F, 0.6F, 0.6F),
            ModelTransform.of(-1.3F, 2.6F, -0.5F, 0.0F, 0.0F, stemAngle)
        );
        ModelPartBuilder bowl = ModelPartBuilder.create()
            .uv(0, 32)
            .cuboid(-0.6F, -0.7F, -0.6F, 1.2F, 1.0F, 1.2F)
            .uv(16, 32)
            .cuboid(-0.45F, -0.95F, -0.45F, 0.9F, 0.3F, 0.9F);
        if (lit) {
            bowl.uv(32, 0).cuboid(-0.35F, -1.1F, -0.35F, 0.7F, 0.2F, 0.7F);
        }

        bong.addChild("bowl", bowl, ModelTransform.origin(-1.3F - 2.8F * (float)Math.cos(stemAngle), 2.6F - 2.8F * (float)Math.sin(stemAngle), -0.5F));
    }
}
