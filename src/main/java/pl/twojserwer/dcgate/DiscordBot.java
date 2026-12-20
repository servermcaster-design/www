package pl.twojserwer.dcgate;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import org.bukkit.Bukkit;

public class DiscordBot extends ListenerAdapter {
    private final DiscordAvatarGate plugin;
    private JDA jda;

    public DiscordBot(DiscordAvatarGate plugin) {
        this.plugin = plugin;
    }

    public void start(String token, String guildId) throws InterruptedException {
        jda = JDABuilder.createDefault(token)
                .addEventListeners(this)
                .build();
        jda.awaitReady();

        var guild = jda.getGuildById(guildId);
        if (guild != null) {
            guild.updateCommands().addCommands(
                Commands.slash("link", "Połącz konto Discord z Minecraftem")
                    .addOption(OptionType.STRING, "kod", "Kod wyświetlony przy próbie wejścia", true)
            ).queue();
        }
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        if (!event.getName().equals("link")) return;

        String code = event.getOption("kod").getAsString().trim().toUpperCase();
        var uuid = plugin.consumePendingCode(code);

        if (uuid == null) {
            event.reply("Nieprawidłowy lub wygasły kod! Spróbuj wejść na serwer ponownie.").setEphemeral(true).queue();
            return;
        }

        String discordId = event.getUser().getId();
        String avatarUrl = event.getUser().getEffectiveAvatarUrl() + "?size=64";

        plugin.getStorage().saveLink(uuid, discordId, avatarUrl);
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> plugin.getPackServer().rebuildPack());

        event.reply("Konta połączone! Możesz już wejść na serwer Minecraft.").setEphemeral(true).queue();
    }

    public void stop() {
        if (jda != null) jda.shutdown();
    }
}