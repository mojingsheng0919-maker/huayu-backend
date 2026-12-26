package com.huayu.flowerisle.b.media.infra;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class MediaImageProcessorTest {

    @Test
    void reencodesAndResizesToJpegWithoutTrustingDeclaredType() throws Exception {
        FlowerIsleProperties properties = new FlowerIsleProperties();
        properties.getMedia().setPublicMaxSide(100);
        properties.getMedia().setPreviewMaxSide(50);
        MediaImageProcessor processor = new MediaImageProcessor(properties);
        BufferedImage source = new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(new Color(10, 80, 190, 128));
            graphics.fillRect(0, 0, 200, 100);
        } finally {
            graphics.dispose();
        }
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(source, "png", png);

        MediaImageProcessor.ProcessedImage result =
                processor.process(png.toByteArray(), "image/png");

        assertThat(result.actualMime()).isEqualTo("image/png");
        assertThat(result.sourceWidth()).isEqualTo(200);
        assertThat(result.sourceHeight()).isEqualTo(100);
        assertThat(MediaImageProcessor.detectMime(result.publicBytes())).isEqualTo("image/jpeg");
        assertThat(MediaImageProcessor.detectMime(result.previewBytes())).isEqualTo("image/jpeg");
        BufferedImage publicImage = ImageIO.read(new ByteArrayInputStream(result.publicBytes()));
        BufferedImage preview = ImageIO.read(new ByteArrayInputStream(result.previewBytes()));
        assertThat(publicImage.getWidth()).isEqualTo(100);
        assertThat(publicImage.getHeight()).isEqualTo(50);
        assertThat(preview.getWidth()).isEqualTo(50);
        assertThat(preview.getHeight()).isEqualTo(25);
    }

    @Test
    void rejectsDeclaredMimeMismatchAndPixelLimitOverflow() throws Exception {
        MediaImageProcessor processor = new MediaImageProcessor(new FlowerIsleProperties());
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB), "png", png);

        assertThatThrownBy(() -> processor.process(png.toByteArray(), "image/jpeg"))
                .isInstanceOf(ImageRejectedException.class);
        assertThatThrownBy(() -> processor.process("not an image".getBytes(), "image/png"))
                .isInstanceOf(ImageRejectedException.class);

        FlowerIsleProperties tiny = new FlowerIsleProperties();
        tiny.getMedia().setMaxPixels(100);
        assertThatThrownBy(
                        () -> new MediaImageProcessor(tiny).process(png.toByteArray(), "image/png"))
                .isInstanceOf(ImageRejectedException.class)
                .hasMessageContaining("上限");
    }
}
