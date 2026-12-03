# Taking the unused Facebook apps off a Portal

A Portal runs a lot of Facebook software in the background: video calling, news, an AI service that
listens for "Hey Portal", and so on. If you only want Lintel and a few media apps, removing what you
don't use makes the screen noticeably smoother. On the Portal this was developed on, taking away the
AI service and a little tuning cut janky frames from about 38% to 15%.

The setup script offers this as a step ("Facebook apps"). To do it by hand:

    adb shell pm uninstall -k --user 0 <package>

**It is reversible.** `-k` keeps the app's data and `--user 0` only removes it for the main user; the
app itself stays on the system. To bring one back:

    adb shell cmd package install-existing --user 0 <package>

The script writes those restore lines to `restore.txt` in its backup folder.

| Package | App | What you lose |
| --- | --- | --- |
| `com.facebook.aloha.app.whatsapp` | WhatsApp | WhatsApp calls |
| `com.facebook.aloha.app.messenger` | Messenger | Messenger calls |
| `com.facebook.aloha.app.portalfeed` | Portal feed | The news and social screens |
| `com.facebook.aloha.app.storytime` | Story Time | Story Time |
| `com.facebook.aloha.app.photobooth` | Photo Booth | Photo Booth |
| `com.facebook.aloha.app.cameraeditor` | Camera editor | Editing photos taken on the Portal |
| `com.facebook.alohaapps.contacts` | Contacts | Video calls from the Portal's own screen |
| `com.facebook.portal.aiservice` | AI service | "Hey Portal" and Smart Camera. The biggest saving |
| `com.android.quicksearchbox` | Search box | Nothing you'd notice |
| `com.android.traceur` | System tracing | Nothing you'd notice |
| `com.facebook.alohaapps.bugreporter` | Bug reporter | Nothing you'd notice |

**What not to touch:** Google's services, the setup app (`com.facebook.alohaapps.devicesetup`) and the
system update packages. This list leaves them alone, and so should any additions. The packages on your
Portal may differ with its software version: `adb shell pm list packages` shows what is installed.

Once Lintel is the home screen you don't need the Portal's own launcher. Hide it from Lintel's All apps
list with `hidden` in `config.json` (see [config.example.json](../config.example.json)) rather than removing it.
