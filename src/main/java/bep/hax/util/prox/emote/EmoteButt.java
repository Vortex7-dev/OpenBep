package bep.hax.util.prox.emote;

import bep.hax.mixin.accessor.ModelPartAccessor;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.model.ModelPartBuilder;
import net.minecraft.client.model.TexturedModelData;
import net.minecraft.client.model.ModelData;
import net.minecraft.client.model.ModelPartData;
import net.minecraft.client.model.ModelPart;

public final class EmoteButt {
    public static final String PART_NAME = "bephax_butt";
    private static final float ROUND = (float) (Math.PI / 4);

    private EmoteButt() {
    }

    public static ModelPart attach(ModelPart body) {
        ModelData data = new ModelData();
        ModelPartData butt = data.getRoot()
            .addChild(
                "bephax_butt",
                ModelPartBuilder.create()
                    .uv(0, 20)
                    .cuboid(-3.6F, -1.0F, -0.8F, 3.4F, 3.4F, 2.6F)
                    .uv(16, 52)
                    .cuboid(0.2F, -1.0F, -0.8F, 3.4F, 3.4F, 2.6F)
                    .uv(2, 20)
                    .cuboid(-1.2F, -0.6F, -0.8F, 2.4F, 2.4F, 2.0F),
                ModelTransform.of(0.0F, 11.0F, 2.0F, 0.0F, 0.0F, 0.0F)
            );
        butt.addChild(
            "bephax_butt_r1",
            ModelPartBuilder.create().uv(0, 20).cuboid(-1.55F, -1.55F, -1.1F, 3.1F, 3.1F, 2.2F),
            ModelTransform.of(-1.9F, 0.7F, 0.5F, 0.0F, 0.0F, (float) (Math.PI / 4))
        );
        butt.addChild(
            "bephax_butt_r2",
            ModelPartBuilder.create().uv(0, 20).cuboid(-1.55F, -1.5F, -1.1F, 3.1F, 3.0F, 2.2F),
            ModelTransform.of(-1.9F, 0.7F, 0.5F, (float) (Math.PI / 4), 0.0F, 0.0F)
        );
        butt.addChild(
            "bephax_butt_l1",
            ModelPartBuilder.create().uv(16, 52).cuboid(-1.55F, -1.55F, -1.1F, 3.1F, 3.1F, 2.2F),
            ModelTransform.of(1.9F, 0.7F, 0.5F, 0.0F, 0.0F, (float) (Math.PI / 4))
        );
        butt.addChild(
            "bephax_butt_l2",
            ModelPartBuilder.create().uv(16, 52).cuboid(-1.55F, -1.5F, -1.1F, 3.1F, 3.0F, 2.2F),
            ModelTransform.of(1.9F, 0.7F, 0.5F, (float) (Math.PI / 4), 0.0F, 0.0F)
        );
        ModelPart part = TexturedModelData.of(data, 64, 64).createModel().getChild("bephax_butt");
        part.visible = false;
        ((ModelPartAccessor)(Object)body).getChildren().put("bephax_butt", part);
        return part;
    }
}
