package io.github.trini3.veneer.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;

import io.github.trini3.veneer.block.VeneerHolder;

public final class VeneerClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		// Wrap every baked frame model so it can repaint its faces with the stored appearance.
		ModelLoadingPlugin.register(pluginContext -> pluginContext.modifyBlockModelAfterBake().register((model, context) -> {
			if (context.state().getBlock() instanceof VeneerHolder holder) {
				// Diagonal frames get their exact faces from code; their JSON models are stepped approximations.
				return new VeneerBlockStateModel(SlopeFrameModel.wrap(model, context.state()), holder, context.state());
			}

			return model;
		}));

		// Diagonal frames' selection outline follows the diagonal instead of their stepped shape.
		SlopeOutline.register();
	}
}
