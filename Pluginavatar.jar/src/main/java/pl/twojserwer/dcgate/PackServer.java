package pl.twojserwer.dcgate;

import com.sun.net.httpserver.HttpServer;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class PackServer {
    private final HttpServer server;
    private final Storage storage;
    private final HttpClient http = HttpClient.newHttpClient();
    private volatile byte[] currentPack = new byte[0];
    private volatile byte[] currentSha1 = new byte[20];

    public PackServer(int port, Storage storage) throws IOException {
        this.storage = storage;
        this.server = HttpServer.create(new InetSocketAddress(port), 0);
        this.server.createContext("/pack.zip", exchange -> {
            byte[] data = currentPack;
            exchange.getResponseHeaders().add("Content-Type", "application/zip");
            exchange.sendResponseHeaders(200, data.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(data);
            }
        });
        this.server.start();
    }

    public void rebuildPack() {
        try (ByteArrayOutputStream baos = new ByteArrayOutputStream();
             ZipOutputStream zip = new ZipOutputStream(baos)) {

            // pack.mcmeta dla 1.21.4 (format 46)
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            String mcmeta = "{\"pack\":{\"pack_format\":46,\"description\":\"Discord Avatars\"}}";
            zip.write(mcmeta.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            StringBuilder providers = new StringBuilder();
            boolean first = true;

            for (Map.Entry<UUID, Character> entry : storage.getAllGlyphs().entrySet()) {
                UUID uuid = entry.getKey();
                char glyph = entry.getValue();
                String url = storage.getAvatarUrl(uuid);
                if (url == null) continue;

                byte[] png = downloadAndResize(url, 8);
                if (png == null) continue;

                String fileName = uuid.toString().replace("-", "") + ".png";
                zip.putNextEntry(new ZipEntry("assets/dcgate/textures/font/" + fileName));
                zip.write(png);
                zip.closeEntry();

                if (!first) providers.append(",");
                first = false;
                String unicodeEscape = String.format("\\u%04x", (int) glyph);
                providers.append(String.format(
                    "{\"type\":\"bitmap\",\"file\":\"dcgate:font/%s\",\"ascent\":7,\"height\":8,\"chars\":[\"%s\"]}",
                    fileName, unicodeEscape
                ));
            }

            zip.putNextEntry(new ZipEntry("assets/dcgate/font/avatars.json"));
            String fontJson = "{\"providers\":[" + providers + "]}";
            zip.write(fontJson.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();

            zip.finish();
            currentPack = baos.toByteArray();
            currentSha1 = MessageDigest.getInstance("SHA-1").digest(currentPack);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private byte[] downloadAndResize(String url, int size) {
        try {
            HttpRequest req = HttpRequest.newBuilder().uri(URI.create(url)).GET().build();
            HttpResponse<InputStream> res = http.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (res.statusCode() != 200) return null;
            BufferedImage src = ImageIO.read(res.body());
            if (src == null) return null;

            BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = scaled.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(src, 0, 0, size, size, null);
            g.dispose();

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(scaled, "png", out);
            return out.toByteArray();
        } catch (Exception e) {
            return null;
        }
    }

    public byte[] getSha1() {
        return currentSha1;
    }

    public void stop() {
        server.stop(0);
    }
}