<p align="center">
  <img src="docs/images/icon.svg" width="96" alt="">
</p>

<h1 align="center">Norish Companion</h1>

<p align="center">
  <strong>Save recipes to your own <a href="https://github.com/norish-recipes/norish">Norish</a> server from Android’s Share menu.</strong><br>
  An unofficial companion for Android 8.0 and later.
</p>

<p align="center">
  <a href="#get-started">Get started</a> ·
  <a href="#import-history">Import history</a> ·
  <a href="#privacy">Privacy</a> ·
  <a href="DEVELOPMENT.md">Development</a>
</p>

<p align="center">
  <img src="docs/images/share.png" width="31%" alt="Choosing one of two recipe links in a shared message">
  &nbsp;
  <img src="docs/images/history.png" width="31%" alt="Import history in dark mode, with imported, failed and queued recipes">
  &nbsp;
  <img src="docs/images/details.png" width="31%" alt="Import details showing the original message, a retry button and a skipped recipe">
</p>

Found a recipe in your browser? Tap **Share → Norish Companion → Import**. You can go straight back to reading while Norish imports the recipe.

If a friend sends a soup recipe, a bread recipe and a link to their favourite bakery in one message, share the whole message. Pick the two recipes and leave the bakery unchecked. Only the links you choose go to Norish.

## Get started

You’ll need a self-hosted [Norish instance](https://github.com/norish-recipes/norish) that your phone can reach, either directly or over a VPN.

1. **Install the app.** The first signed APK is coming to [GitHub Releases](https://github.com/aidan-/norish-companion/releases). Until then, you can [build from source](DEVELOPMENT.md#development-setup).
2. **Create an API key.** In Norish, open **Settings → API keys** and create a key for your phone.
3. **Connect.** Enter your server URL (for example, `https://recipes.example.com`) and API key. Tap **Test connection**, then **Save and continue**.
4. **Share a recipe.** Choose **Norish Companion** from the Android Share menu in any app that shares links as text. Confirm the link or select several to import separately.

The companion recognises HTTP and HTTPS links and removes exact repeats within a share. Norish handles the recipe extraction, so supported sites depend on your server.

## Import history

Tap **Done** after sending a link. If you’re offline, the app saves the request on your phone and waits for connectivity. Open **Import history** to follow progress, or pull down to check for updates.

| Status | What it means |
| --- | --- |
| **Queued** or **Importing** | Norish accepted the link. The app checks progress in the background. |
| **Imported** or **Already imported** | The recipe is in your Norish library. |
| **Retrying** | A temporary problem interrupted the request. The card shows when the app will try again. |
| **Failed** | Open the entry for details. Tap the retry icon to try again. |
| **Skipped** | You left this link unchecked. Tap the send icon to import it later. |

Tap a history card to review the original message, open a link in your browser or copy its URL.

<details>
<summary><strong>What if an import gets stuck?</strong></summary>

- **Import already in progress:** Norish is already processing that URL and didn’t return a tracking ID. Check your library for the result.
- **Automatic checks paused:** Pull down on the history list or open the entry and tap the refresh icon. This checks the existing job without submitting the recipe again.
- **Authentication required:** Tap the warning in history, test your credentials and save. If you replace your key, choose **Resume imports** only when the new key belongs to the same account on the same server.
- **Server unreachable:** Check that your phone can open the server URL. If Norish is only available at home, reconnect to your home network or VPN.

</details>

## Privacy

The app connects directly to your Norish server. It encrypts your API key using Android Keystore. **Use HTTPS** whenever possible: plain HTTP exposes your key and recipe URLs in transit.

Your phone keeps the original shared text, including any private messages and skipped links, in local history. Changing connections doesn’t erase it. Use **Delete entry** or **Clear history** to remove local records without deleting recipes from Norish.

## Acknowledgements and transparency

Norish Companion is an independent, unofficial project. It’s not affiliated with, endorsed by or maintained by the Norish team. Please [report companion app issues here](https://github.com/aidan-/norish-companion/issues).

**AI-assisted development.** AI tools helped design the interface and app icon, write and review code, develop tests and prepare the documentation. The companion app itself doesn’t send your shared text or links to an AI service. Any use of AI for recipe imports depends on how your Norish server is configured.

---

Built with Kotlin and Jetpack Compose. [MIT License](LICENSE) · [Development guide](DEVELOPMENT.md) · [Release guide](RELEASING.md)
