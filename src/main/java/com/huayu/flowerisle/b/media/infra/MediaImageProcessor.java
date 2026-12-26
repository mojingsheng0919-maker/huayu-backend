package com.huayu.flowerisle.b.media.infra;

import com.huayu.flowerisle.b.config.FlowerIsleProperties;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.Locale;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.stereotype.Component;

/**
 * 受限解码 + 去元数据重编码。只把解码后的像素写到新的 JPEG，原文件中的 EXIF/XMP/评论等不会带入衍生图。
 */
@Component
public class MediaImageProcessor {

    private final FlowerIsleProperties properties;

    public MediaImageProcessor(FlowerIsleProperties properties) {
        this.properties = properties;
        ImageIO.setUseCache(false);
    }

    public ProcessedImage process(byte[] original, String declaredMime) {
        String actualMime = detectMime(original);
        if (actualMime == null) {
            throw new ImageRejectedException("文件不是可识别的 JPEG、PNG 或 WebP 图片");
        }
        if (!actualMime.equalsIgnoreCase(declaredMime)) {
            throw new ImageRejectedException("文件真实格式与声明类型不一致");
        }
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(original))) {
            if (input == null) {
                throw new ImageRejectedException("图片无法解码");
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new ImageRejectedException("图片格式解码器不可用");
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                FlowerIsleProperties.Media limits = properties.getMedia();
                if (width <= 0
                        || height <= 0
                        || width > limits.getMaxSide()
                        || height > limits.getMaxSide()
                        || (long) width * height > limits.getMaxPixels()) {
                    throw new ImageRejectedException("图片尺寸或像素数超过处理上限");
                }
                BufferedImage decoded = reader.read(0);
                BufferedImage rgb = toOpaqueRgb(decoded);
                BufferedImage publicImage = resize(rgb, limits.getPublicMaxSide());
                BufferedImage preview = resize(rgb, limits.getPreviewMaxSide());
                return new ProcessedImage(
                        actualMime,
                        width,
                        height,
                        encodeJpeg(publicImage, limits.getJpegQuality()),
                        encodeJpeg(preview, limits.getJpegQuality()));
            } finally {
                reader.dispose();
            }
        } catch (ImageRejectedException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new ImageRejectedException("图片无法解码或内容损坏");
        }
    }

    public static String detectMime(byte[] bytes) {
        if (bytes == null || bytes.length < 12) {
            return null;
        }
        if ((bytes[0] & 0xff) == 0xff
                && (bytes[1] & 0xff) == 0xd8
                && (bytes[2] & 0xff) == 0xff) {
            return "image/jpeg";
        }
        if ((bytes[0] & 0xff) == 0x89
                && bytes[1] == 0x50
                && bytes[2] == 0x4e
                && bytes[3] == 0x47
                && bytes[4] == 0x0d
                && bytes[5] == 0x0a
                && bytes[6] == 0x1a
                && bytes[7] == 0x0a) {
            return "image/png";
        }
        if (bytes[0] == 'R'
                && bytes[1] == 'I'
                && bytes[2] == 'F'
                && bytes[3] == 'F'
                && bytes[8] == 'W'
                && bytes[9] == 'E'
                && bytes[10] == 'B'
                && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }

    private static BufferedImage toOpaqueRgb(BufferedImage source) {
        BufferedImage target =
                new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, source.getWidth(), source.getHeight());
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static BufferedImage resize(BufferedImage source, int maxSide) {
        int longest = Math.max(source.getWidth(), source.getHeight());
        if (longest <= maxSide) {
            return source;
        }
        double scale = (double) maxSide / longest;
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setRenderingHint(
                    RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(
                    RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] encodeJpeg(BufferedImage image, float quality) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new ImageRejectedException("图片编码器不可用");
        }
        ImageWriter writer = writers.next();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(stream);
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(Math.max(0.1f, Math.min(1.0f, quality)));
            writer.write(null, new IIOImage(image, null, null), param);
            stream.flush();
            return output.toByteArray();
        } catch (IOException ex) {
            throw new ImageRejectedException("图片重编码失败");
        } finally {
            writer.dispose();
        }
    }

    public record ProcessedImage(
            String actualMime,
            int sourceWidth,
            int sourceHeight,
            byte[] publicBytes,
            byte[] previewBytes) {}
}

