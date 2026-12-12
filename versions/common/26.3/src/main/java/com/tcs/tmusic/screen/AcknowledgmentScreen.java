package com.tcs.tmusic.screen;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import com.mojang.blaze3d.Blaze3D;
import java.net.URI;
import org.jetbrains.annotations.NotNull;

public class AcknowledgmentScreen extends ConcertoScreen {

    public AcknowledgmentScreen(Screen parent) {
        super(Component.translatable("tmusic.screen.acknowledgement"), parent);
    }

    @Override
    protected void init() {
        super.init();
        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.donate.afdian"),
                button -> Blaze3D.openUri(URI.create("https://afdian.com/a/gregtao")
        )).pos(this.width / 2 - 75, 40).size(150, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.donate.bilibili"),
                button -> Blaze3D.openUri(URI.create("https://space.bilibili.com/491552285")
        )).pos(this.width / 2 - 75, 65).size(150, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.donate.ko-fi"),
                button -> Blaze3D.openUri(URI.create("https://ko-fi.com/gregtao")
        )).pos(this.width / 2 - 75, 90).size(150, 20).build());
        this.addRenderableWidget(Button.builder(Component.translatable("tmusic.donate.supporters"),
                button -> Blaze3D.openUri(URI.create("https://github.com/GregTaoo/Concerto/blob/dev/supporters.md")
        )).pos(this.width / 2 - 75, 115).size(150, 20).build());
    }

    @Override
    public void extractRenderState(@NotNull GuiGraphicsExtractor matrices, int mouseX, int mouseY, float delta) {
        super.extractRenderState(matrices, mouseX, mouseY, delta);
        Font renderer = Minecraft.getInstance().font;
        Component text = Component.translatable("tmusic.thank_you");
        matrices.centeredText(renderer, text, this.width / 2, 150, 0xffffffff);
    }
}
