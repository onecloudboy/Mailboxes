# Mailboxes

A Spigot/Paper plugin (26.2) for designating storage containers as mailboxes with chat notifications. For Minecraft 1.20+, use release `v1.0.0-1.20`.

## Features

- Supports chests, double chests, barrels, and all shulker box variants.
- Sends a chat notification when another player deposits items into a mailbox while the owner is online.
- Sends a chat notification on login when a mailbox has items inside.
- Configurable notification cooldown and sound effects.
- Protection against unauthorized breaking, explosions, pistons, entity block changes, hopper extraction, and item removal (`prevent-mail-theft`, enabled by default).
- Admin support for setting, inspecting, and removing other players' mailboxes.
- Persistent YAML storage (`mailboxes.yml`).

## Commands

- `/mailbox set [player]` - Designate the container you are looking at (within 5 blocks) as a mailbox.
- `/mailbox remove [player]` - Remove a mailbox designation.
- `/mailbox info [player]` - View mailbox location, type, and item count.
- `/mailbox reload` - Reload `config.yml`.
- `/mailbox help` - Show command help.

Aliases: `/mb`, `/postbox`

## Permissions

- `mailbox.use` (default: `true`) - Use `/mailbox set`, `/mailbox remove`, and `/mailbox info` for your own mailbox.
- `mailbox.admin` (default: `op`) - Reload configuration and manage other players' mailboxes.
- `mailbox.bypass` (default: `op`) - Break mailboxes belonging to other players.

## Building

Requires Java 25+.

```bash
mvn clean package
```

Output JAR: `target/mailboxes-1.0.3-26.2.jar`

## Installation

1. Download the [latest JAR](https://github.com/onecloudboy/Mailboxes/releases/latest/download/mailboxes-1.0.2-26.2.jar).
2. Copy the JAR into your server's `plugins/` directory.
3. Start or restart the server.
4. Edit `plugins/Mailboxes/config.yml` as needed and run `/mailbox reload`.

## License

Licensed under the GNU General Public License v3.0. See [LICENSE](LICENSE).

## AI Disclosure

Generative AI tools were used during the development of this project to assist with code generation, debugging, and documentation. All AI-generated outputs were reviewed, tested, and modified by the maintainer(s) to ensure accuracy, security, and quality.
