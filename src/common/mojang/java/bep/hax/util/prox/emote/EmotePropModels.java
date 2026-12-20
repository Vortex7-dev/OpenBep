package bep.hax.util.prox.emote;

import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;

public final class EmotePropModels {
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath("bephax", "textures/emote/props.png");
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

    public static RenderType renderLayer() {
        return RenderTypes.entityTranslucent(TEXTURE);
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
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition root = mesh.getRoot();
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

        return LayerDefinition.create(mesh, 64, 128).bakeRoot().getChild("prop");
    }

    private static void mug(PartDefinition root) {
        CubeListBuilder cubes = CubeListBuilder.create()
            .texOffs(0, 48)
            .addBox(-1.5F, -1.7F, -1.5F, 3.0F, 3.4F, 3.0F)
            .texOffs(0, 0)
            .addBox(-1.6F, -1.1F, -1.6F, 3.2F, 0.6F, 3.2F)
            .texOffs(48, 32)
            .addBox(-1.2F, -1.76F, -1.2F, 2.4F, 0.2F, 2.4F)
            .texOffs(0, 48)
            .addBox(-2.5F, -1.0F, -0.3F, 1.0F, 0.5F, 0.6F)
            .texOffs(0, 48)
            .addBox(-2.5F, -0.5F, -0.3F, 0.5F, 1.0F, 0.6F)
            .texOffs(0, 48)
            .addBox(-2.5F, 0.5F, -0.3F, 1.0F, 0.5F, 0.6F);
        root.addOrReplaceChild("prop", cubes, PartPose.ZERO);
    }

    private static void bell(PartDefinition root) {
        CubeListBuilder cubes = CubeListBuilder.create()
            .texOffs(48, 32)
            .addBox(-0.3F, -0.5F, -0.3F, 0.6F, 3.1F, 0.6F)
            .texOffs(32, 48)
            .addBox(-0.7F, 2.6F, -0.7F, 1.4F, 0.6F, 1.4F)
            .texOffs(32, 48)
            .addBox(-1.1F, 3.2F, -1.1F, 2.2F, 1.4F, 2.2F)
            .texOffs(32, 48)
            .addBox(-1.4F, 4.6F, -1.4F, 2.8F, 0.5F, 2.8F)
            .texOffs(48, 0)
            .addBox(-0.3F, 5.1F, -0.3F, 0.6F, 0.5F, 0.6F);
        root.addOrReplaceChild("prop", cubes, PartPose.ZERO);
    }

    private static void gift(PartDefinition root, int skin) {
        int boxU = skin % 2 * 32;
        int boxV = 64 + skin / 2 * 16;
        int ribbonU = GIFT_RIBBON[skin][0];
        int ribbonV = GIFT_RIBBON[skin][1];
        CubeListBuilder cubes = CubeListBuilder.create()
            .texOffs(boxU, boxV)
            .addBox(-2.5F, -2.25F, -2.5F, 5.0F, 4.5F, 5.0F)
            .texOffs(boxU, boxV)
            .addBox(-2.75F, -2.75F, -2.75F, 5.5F, 1.3F, 5.5F)
            .texOffs(ribbonU, ribbonV)
            .addBox(-0.5F, -2.85F, -2.85F, 1.0F, 5.25F, 5.7F)
            .texOffs(ribbonU, ribbonV)
            .addBox(-2.85F, -2.85F, -0.5F, 5.7F, 5.25F, 1.0F)
            .texOffs(ribbonU, ribbonV)
            .addBox(-1.7F, -3.9F, -0.5F, 1.4F, 1.1F, 1.0F)
            .texOffs(ribbonU, ribbonV)
            .addBox(0.3F, -3.9F, -0.5F, 1.4F, 1.1F, 1.0F)
            .texOffs(ribbonU, ribbonV)
            .addBox(-0.4F, -3.5F, -0.6F, 0.8F, 0.7F, 1.2F);
        root.addOrReplaceChild("prop", cubes, PartPose.ZERO);
    }

    private static void cigarette(PartDefinition root, boolean lit) {
        CubeListBuilder cubes = CubeListBuilder.create().texOffs(16, 0).addBox(-0.3F, -0.3F, 0.3F, 0.6F, 0.6F, 0.8F);
        if (lit) {
            cubes.texOffs(0, 0)
                .addBox(-0.3F, -0.3F, -2.1F, 0.6F, 0.6F, 2.4F)
                .texOffs(48, 0)
                .addBox(-0.28F, -0.28F, -2.4F, 0.56F, 0.56F, 0.3F)
                .texOffs(32, 0)
                .addBox(-0.24F, -0.24F, -2.7F, 0.48F, 0.48F, 0.3F);
        } else {
            cubes.texOffs(0, 0).addBox(-0.3F, -0.3F, -2.4F, 0.6F, 0.6F, 2.7F);
        }

        root.addOrReplaceChild("prop", cubes, PartPose.ZERO);
    }

    private static void joint(PartDefinition root, boolean lit) {
        CubeListBuilder cubes = CubeListBuilder.create()
            .texOffs(16, 16)
            .addBox(-0.25F, -0.25F, 0.4F, 0.5F, 0.5F, 0.9F)
            .texOffs(0, 16)
            .addBox(-0.35F, -0.35F, -1.5F, 0.7F, 0.7F, 1.9F)
            .texOffs(0, 16)
            .addBox(-0.42F, -0.42F, -2.3F, 0.84F, 0.84F, 0.8F);
        if (lit) {
            cubes.texOffs(48, 0)
                .addBox(-0.36F, -0.36F, -2.55F, 0.72F, 0.72F, 0.3F)
                .texOffs(32, 0)
                .addBox(-0.3F, -0.3F, -2.75F, 0.6F, 0.6F, 0.25F);
        } else {
            cubes.texOffs(16, 16).addBox(-0.2F, -0.2F, -2.65F, 0.4F, 0.4F, 0.4F);
        }

        root.addOrReplaceChild("prop", cubes, PartPose.ZERO);
    }

    private static void heart(PartDefinition root) {
        float u = 0.45F;
        float d = 0.7F;
        CubeListBuilder cubes = CubeListBuilder.create();
        cubes.texOffs(0, 48)
            .addBox(-2.5F * u, -3.0F * u, -d / 2.0F, 2.0F * u, u, d)
            .texOffs(0, 48)
            .addBox(0.5F * u, -3.0F * u, -d / 2.0F, 2.0F * u, u, d)
            .texOffs(0, 48)
            .addBox(-3.5F * u, -2.0F * u, -d / 2.0F, 7.0F * u, 2.0F * u, d)
            .texOffs(0, 48)
            .addBox(-2.5F * u, 0.0F, -d / 2.0F, 5.0F * u, u, d)
            .texOffs(0, 48)
            .addBox(-1.5F * u, u, -d / 2.0F, 3.0F * u, u, d)
            .texOffs(0, 48)
            .addBox(-0.5F * u, 2.0F * u, -d / 2.0F, u, u, d)
            .texOffs(16, 48)
            .addBox(-2.5F * u, -2.0F * u, -d / 2.0F - 0.05F, u, u, 0.1F);
        root.addOrReplaceChild("prop", cubes, PartPose.ZERO);
    }

    private static void bong(PartDefinition root, boolean lit) {
        PartDefinition bong = root.addOrReplaceChild(
            "prop",
            CubeListBuilder.create()
                .texOffs(48, 16)
                .addBox(-1.3F, 2.9F, -1.3F, 2.6F, 1.3F, 2.6F)
                .texOffs(32, 16)
                .addBox(-0.7F, -6.0F, -0.7F, 1.4F, 8.0F, 1.4F)
                .texOffs(32, 16)
                .addBox(-0.9F, -6.4F, -0.9F, 1.8F, 0.5F, 1.8F)
                .texOffs(32, 32)
                .addBox(-1.6F, 2.0F, -1.6F, 3.2F, 2.4F, 3.2F),
            PartPose.ZERO
        );
        float stemAngle = (float)Math.toRadians(35.0);
        bong.addOrReplaceChild(
            "stem",
            CubeListBuilder.create().texOffs(32, 32).addBox(-2.8F, -0.3F, -0.3F, 2.8F, 0.6F, 0.6F),
            PartPose.offsetAndRotation(-1.3F, 2.6F, -0.5F, 0.0F, 0.0F, stemAngle)
        );
        CubeListBuilder bowl = CubeListBuilder.create()
            .texOffs(0, 32)
            .addBox(-0.6F, -0.7F, -0.6F, 1.2F, 1.0F, 1.2F)
            .texOffs(16, 32)
            .addBox(-0.45F, -0.95F, -0.45F, 0.9F, 0.3F, 0.9F);
        if (lit) {
            bowl.texOffs(32, 0).addBox(-0.35F, -1.1F, -0.35F, 0.7F, 0.2F, 0.7F);
        }

        bong.addOrReplaceChild("bowl", bowl, PartPose.offset(-1.3F - 2.8F * (float)Math.cos(stemAngle), 2.6F - 2.8F * (float)Math.sin(stemAngle), -0.5F));
    }
}
