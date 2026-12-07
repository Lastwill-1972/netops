package com.lastwill.ops.service;

import com.lastwill.ops.common.BizException;
import com.lastwill.ops.dto.CaptchaResp;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 图片验证码：生成 4 位字符画成 PNG，答案存 Redis 两分钟，校验一次即作废。
 * 不用第三方验证码库：Java2D 画一张图二十来行，答辩时能一行一行讲清楚。
 */
@Service
public class CaptchaService {

    private static final Logger log = LoggerFactory.getLogger(CaptchaService.class);
    private static final String PREFIX = "netops:captcha:";
    private static final Duration TTL = Duration.ofMinutes(2);
    /** 去掉 0 O、1 I l 这类肉眼难分的字符 */
    private static final String CHARS = "23456789ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final int WIDTH = 120;
    private static final int HEIGHT = 40;

    private final StringRedisTemplate redisTemplate;
    private final SecureRandom random = new SecureRandom();
    /** Redis 挂了也不能登不上：本机兜底，过期时间与 Redis 一致 */
    private final Map<String, Item> fallback = new ConcurrentHashMap<>();

    public CaptchaService(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    public CaptchaResp create() {
        String code = randomCode();
        String key = UUID.randomUUID().toString().replace("-", "");
        save(key, code);
        return new CaptchaResp(key, "data:image/png;base64," + render(code), (int) TTL.toSeconds());
    }

    /** 校验并立即作废：一个 key 只能用一次，答错也要重新拿。 */
    public void verify(String key, String code) {
        if (key == null || key.isBlank() || code == null || code.isBlank()) {
            throw new BizException(400, "请输入验证码");
        }
        String expect = take(key);
        if (expect == null || !expect.equalsIgnoreCase(code.trim())) {
            throw new BizException(400, "验证码不正确或已过期");
        }
    }

    private void save(String key, String code) {
        try {
            redisTemplate.opsForValue().set(PREFIX + key, code, TTL);
        } catch (RuntimeException e) {
            log.warn("Redis 不可用，验证码改存本机 key={}", key);
            fallback.put(key, new Item(code, System.currentTimeMillis() + TTL.toMillis()));
        }
    }

    private String take(String key) {
        String code = null;
        try {
            code = redisTemplate.opsForValue().get(PREFIX + key);
            redisTemplate.delete(PREFIX + key);
        } catch (RuntimeException e) {
            log.warn("Redis 不可用，验证码从本机取 key={}", key);
        }
        if (code != null) {
            return code;
        }
        Item item = fallback.remove(key);
        if (item == null || item.expireAt() < System.currentTimeMillis()) {
            return null;
        }
        return item.code();
    }

    private String randomCode() {
        StringBuilder sb = new StringBuilder(4);
        for (int i = 0; i < 4; i++) {
            sb.append(CHARS.charAt(random.nextInt(CHARS.length())));
        }
        return sb.toString();
    }

    private String render(String code) {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(245, 247, 250));
        g.fillRect(0, 0, WIDTH, HEIGHT);

        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 6; i++) {
            g.setColor(randomColor(140, 210));
            g.drawLine(random.nextInt(WIDTH), random.nextInt(HEIGHT), random.nextInt(WIDTH), random.nextInt(HEIGHT));
        }

        g.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 26));
        for (int i = 0; i < code.length(); i++) {
            Graphics2D cg = (Graphics2D) g.create();
            int x = 12 + i * 26;
            int y = 28 + random.nextInt(6) - 3;
            cg.rotate((random.nextDouble() - 0.5) * 0.5, x, y);
            cg.setColor(randomColor(30, 110));
            cg.drawString(String.valueOf(code.charAt(i)), x, y);
            cg.dispose();
        }

        for (int i = 0; i < 40; i++) {
            image.setRGB(random.nextInt(WIDTH), random.nextInt(HEIGHT), randomColor(120, 200).getRGB());
        }
        g.dispose();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return Base64.getEncoder().encodeToString(out.toByteArray());
        } catch (IOException e) {
            log.error("验证码图片生成失败", e);
            throw new BizException(500, "验证码生成失败");
        }
    }

    private Color randomColor(int low, int high) {
        return new Color(low + random.nextInt(high - low), low + random.nextInt(high - low), low + random.nextInt(high - low));
    }

    private record Item(String code, long expireAt) {
    }
}
