package pl.twojserwer.dcgate;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.net.URI;
import java.security.SecureRandom;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class DiscordAvatarGate extends JavaPlugin implements Listener {

    private Storage storage;
    private PackServer packServer;
    private DiscordBot bot;

    private final Map<String, PendingCode> pendingCodes = new ConcurrentHashMap<>();
    private final Map<UUID, String> uuidToCode = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();
    private final MiniMessage mm = MiniMessage.miniMessage();

    record PendingCode(UUID uuid, long expiresAt) {}

    @Override
    public void onEnable() {
        saveDefaultConfig();
        this.storage = new Storage(getDataFolder());

        try {
            int port = getConfig().getInt("pack.port", 8085);
            this.packServer = new PackServer(port, storage);
            this.packServer.rebuildPack();

            String token = getConfig().getString("discord.token");
            String guildId = getConfig().getString("discord.guild-id");
            this.bot = new DiscordBot(this);
            Bukkit.getScheduler().runTaskAsynchronously(this, () -> {
                try {
                    bot.start(token, guildId);
                    getLogger().info("Bot Discord połączony!");
                } catch (Exception e) {
                    getLogger().severe("Błąd startu bota Discord: " + e.getMessage());
                }
            });
        } catch (Exception e) {
            getLogger().severe("Nie udało się uruchomić serwera paczki zasobów: " + e.getMessage());
        }

        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public void onDisable() {
        if (bot != null) bot.stop();
        if (packServer != null) packServer.stop();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        UUID uuid = event.getUniqueId();
        if (storage.isLinked(uuid)) return;

        String code = getOrCreateCode(uuid);
        String msg = getConfig().getString("messages.kick-unlinked", "Wpisz /link %code% na Discordzie")
                .replace("%code%", code);

        event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, mm.deserialize(msg));
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        Character glyph = storage.getGlyph(player.getUniqueId());
        if (glyph == null) return;

        // Wyślij resource pack z avatarami
        String host = getConfig().getString("pack.host", "127.0.0.1");
        int port = getConfig().getInt("pack.port", 8085);
        boolean required = getConfig().getBoolean("pack.required", true);
        String url = "http://" + host + ":" + port + "/pack.zip";

        byte[] sha1 = packServer.getSha1();
        String hex = bytesToHex(sha1);

        ResourcePackInfo info = ResourcePackInfo.resourcePackInfo()
                .uri(URI.create(url))
                .hash(hex)
                .build();

        player.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(info)
                .required(required)
                .build());

        // Ustaw avatar przy nicku na TAB i w displayName
        Component avatar = Component.text(String.valueOf(glyph))
                .font(Key.key("dcgate", "avatars"));
        Component display = avatar.append(Component.space()).append(Component.text(player.getName()));

        player.playerListName(display);
        player.displayName(display);
    }

    private String getOrCreateCode(UUID uuid) {
        String existing = uuidToCode.get(uuid);
        if (existing != null) {
            PendingCode pc = pendingCodes.get(existing);
            if (pc != null && pc.expiresAt > System.currentTimeMillis()) {
                return existing;
            }
        }
        String chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 6; i++) sb.append(chars.charAt(random.nextInt(chars.length())));
        String code = sb.toString();

        pendingCodes.put(code, new PendingCode(uuid, System.currentTimeMillis() + 5 * 60_000L));
        uuidToCode.put(uuid, code);
        return code;
    }

    public UUID consumePendingCode(String code) {
        PendingCode pc = pendingCodes.remove(code);
        if (pc == null || pc.expiresAt < System.currentTimeMillis()) return null;
        uuidToCode.remove(pc.uuid);
        return pc.uuid;
    }

    public Storage getStorage() { return storage; }
    public PackServer getPackServer() { return packServer; }

    private String bytesToHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder();
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }
}