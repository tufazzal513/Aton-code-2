package com.atoncode.app.core.termux

import java.util.Locale

data class TermuxLocalizedCopy(
    val isBangla: Boolean,
    val missingTitle: String,
    val missingBody: String,
    val playStoreWarning: String,
    val openFdroid: String,
    val openGithub: String,
    val iInstalledIt: String,
    val openOnceTitle: String,
    val openOnceBody: String,
    val openTermuxBtn: String,
    val recheckBtn: String,
    val permTitle: String,
    val permBody: String,
    val allowPermBtn: String,
    val extAppsTitle: String,
    val extAppsSteps: String,
    val copyCmdBtn: String,
    val copiedFeedback: String,
    val storageTermuxTitle: String,
    val storageTermuxSteps: String,
    val allFilesTitle: String,
    val allFilesBody: String,
    val openSettingsBtn: String,
    val installPkgsTitle: String,
    val installPkgsBody: String,
    val installPkgsBtn: String,
    val installingPkgsText: String,
    val connectedTitle: String,
    val connectedBody: String,
    val accessEnforcementNote: String,
    val interactiveTitle: String,
    val interactiveBody: String
)

object TermuxStrings {

    fun isBangla(appLanguage: String): Boolean = when (appLanguage.lowercase()) {
        "bn" -> true
        "en" -> false
        else -> Locale.getDefault().language.equals("bn", ignoreCase = true)
    }

    fun copyFor(appLanguage: String): TermuxLocalizedCopy {
        val bn = isBangla(appLanguage)
        return if (bn) {
            TermuxLocalizedCopy(
                isBangla = true,
                missingTitle = "Termux ইনস্টল করা নেই",
                missingBody = "Python, Git, Node.js ও pkg চালাতে আপনার ফোনে Termux অ্যাপ ইনস্টল থাকতে হবে।",
                playStoreWarning = "সতর্কতা: Google Play Store-এর পুরোনো Termux ব্যবহার করবেন না — এটি আধুনিক Android-এ ঠিকমতো কাজ করে না। F-Droid বা GitHub থেকে ইনস্টল করুন।",
                openFdroid = "F-Droid পেজ খুলুন",
                openGithub = "GitHub Releases খুলুন",
                iInstalledIt = "ইনস্টল করেছি",
                openOnceTitle = "Termux একবার খুলুন",
                openOnceBody = "Termux একবার খুলুন এবং প্রম্পট (~$) আসা পর্যন্ত অপেক্ষা করুন, তারপর ATON-এ ফিরে আসুন।",
                openTermuxBtn = "Termux খুলুন",
                recheckBtn = "পুনরায় যাচাই করুন",
                permTitle = "Termux রান পারমিশন দিন",
                permBody = "ATON CODE যাতে Termux-এ কমান্ড চালাতে পারে সেজন্য com.termux.permission.RUN_COMMAND অনুমতি প্রয়োজন।",
                allowPermBtn = "অনুমতি দিন",
                extAppsTitle = "Termux-এ External Apps চালু করুন",
                extAppsSteps = "১) Termux স্ক্রিনে চেপে ধরে রাখুন (Long press)\n২) Paste চাপুন\n৩) Enter চাপুন\n৪) termux-reload-settings লিখে Enter চাপুন\n৫) ATON-এ ফিরে আসুন",
                copyCmdBtn = "কমান্ড কপি করুন",
                copiedFeedback = "কমান্ড কপি করা হয়েছে",
                storageTermuxTitle = "Termux-এ Storage অনুমতি দিন",
                storageTermuxSteps = "এই প্রজেক্ট /storage/emulated/0-এর ভেতরে আছে। Termux-এ কমান্ডটি Paste করে Enter চাপুন এবং Storage অনুমতি দিন, তারপর ATON-এ ফিরে আসুন।",
                allFilesTitle = "ATON-এর All Files Access",
                allFilesBody = "Android নিরাপত্তার কারণে নিচের সুইচটি আপনাকেই হাতে চালু করতে হবে যাতে ATON ও Termux একই প্রজেক্ট ফোল্ডারে কাজ করতে পারে।",
                openSettingsBtn = "সেটিংস খুলুন",
                installPkgsTitle = "Python, Git এবং Node.js ইনস্টল করুন",
                installPkgsBody = "Termux কানেক্ট হয়েছে, তবে Python পাওয়া যায়নি। এক ক্লিকে pkg install -y python git nodejs চালাতে চান?",
                installPkgsBtn = "প্যাকেজ ইনস্টল করুন",
                installingPkgsText = "Termux-এ python, git এবং nodejs ইনস্টল হচ্ছে…",
                connectedTitle = "Termux কানেক্টেড",
                connectedBody = "আপনার এজেন্ট এখন Termux-এ কমান্ড চালাতে পারবে। নিচে অ্যাক্সেস লেভেল বেছে নিন:",
                accessEnforcementNote = "অ্যাক্সেস লেভেল ATON CODE অ্যাপের ভেতর থেকে নিয়ন্ত্রণ করা হয় (Termux নিজে নয়)।",
                interactiveTitle = "ইন্টারেক্টিভ কমান্ড — Termux-এ খুলুন",
                interactiveBody = "এই কমান্ডটি কীবোর্ড ইনপুট চায়, তাই ব্যাকগ্রাউন্ডে চালানো যাবে না। Termux সেশনে সরাসরি খুলুন।"
            )
        } else {
            TermuxLocalizedCopy(
                isBangla = false,
                missingTitle = "Install Termux",
                missingBody = "ATON CODE runs Python, Git, Node.js, pkg and network tools inside the real Termux app.",
                playStoreWarning = "Warning: Do NOT install the outdated Google Play Store build of Termux. Use F-Droid or GitHub Releases.",
                openFdroid = "Open F-Droid page",
                openGithub = "Open GitHub releases",
                iInstalledIt = "I installed it",
                openOnceTitle = "Open Termux once",
                openOnceBody = "Open it once and wait until the prompt (~$) appears, then come back to ATON.",
                openTermuxBtn = "Open Termux",
                recheckBtn = "Re-check",
                permTitle = "Allow RUN_COMMAND permission",
                permBody = "Grant ATON CODE the Termux RUN_COMMAND permission so it can execute commands on your behalf.",
                allowPermBtn = "Allow permission",
                extAppsTitle = "Enable external apps in Termux",
                extAppsSteps = "1) Press and hold on the Termux screen\n2) Tap Paste\n3) Press Enter\n4) Type termux-reload-settings and press Enter\n5) Come back to ATON",
                copyCmdBtn = "Copy command",
                copiedFeedback = "Command copied",
                storageTermuxTitle = "Allow storage in Termux",
                storageTermuxSteps = "Your project is under /storage/emulated/0. Paste this command in Termux, press Enter, allow storage access, then come back to ATON.",
                allFilesTitle = "All files access for ATON",
                allFilesBody = "Android requires you to flip this switch manually so ATON and Termux share access to /storage/emulated/0.",
                openSettingsBtn = "Open All files settings",
                installPkgsTitle = "Install python, git and nodejs",
                installPkgsBody = "Termux is connected, but python was not found. Install python, git and nodejs now?",
                installPkgsBtn = "Install python, git and nodejs",
                installingPkgsText = "Running pkg install -y python git nodejs in Termux…",
                connectedTitle = "Termux connected",
                connectedBody = "The agent can now run commands inside Termux. Choose the access level below:",
                accessEnforcementNote = "Access levels are enforced by ATON CODE before sending commands (not by Termux itself).",
                interactiveTitle = "Interactive command requires Termux",
                interactiveBody = "This command reads interactive input and cannot run in the background. Open it directly in a visible Termux session."
            )
        }
    }

    fun permissionHelpText(permissionKey: String, appLanguage: String): String {
        val bn = isBangla(appLanguage)
        return when (permissionKey.lowercase()) {
            "storage_all_files" -> if (bn) {
                "All files access (MANAGE_EXTERNAL_STORAGE): /storage/emulated/0-এ প্রজেক্ট ফাইল পড়তে ও লিখতে Settings → Apps → ATON CODE → Special app access → All files access চালু করুন।"
            } else {
                "All files access (MANAGE_EXTERNAL_STORAGE): Required to read/write shared storage projects under /storage/emulated/0. Open ATON App Info / All Files Access and toggle Allow access to manage all files."
            }
            "notifications" -> if (bn) {
                "Notifications (POST_NOTIFICATIONS): ব্যাকগ্রাউন্ড টাস্ক চলাকালীন স্ট্যাটাস ও টাস্ক শেষ হওয়ার নোটিফিকেশন দেখায়।"
            } else {
                "Notifications (POST_NOTIFICATIONS): Shows the foreground working notification so Android keeps long-running tasks alive and alerts you on completion."
            }
            "battery" -> if (bn) {
                "Battery Unrestricted: ATON এবং Termux উভয়ের জন্য Settings → Battery → Unrestricted দিন যেন ব্যাকগ্রাউন্ডে কমান্ড বন্ধ না হয়।"
            } else {
                "Ignore battery optimization: Set Battery to Unrestricted for both ATON CODE and Termux (plus OEM Autostart / Display over other apps for Termux) so background commands are not killed."
            }
            "termux_run_command" -> if (bn) {
                "Termux RUN_COMMAND: Termux ইনস্টল ও একবার চালু থাকার পর সিস্টেম ডায়ালগে Allow চাপুন; এরপর ~/.termux/termux.properties-এ allow-external-apps=true সেট করুন।"
            } else {
                "Termux RUN_COMMAND (com.termux.permission.RUN_COMMAND): Grant the runtime permission dialog, open Termux once until ~$ appears, and set allow-external-apps=true in ~/.termux/termux.properties."
            }
            "install_unknown_apps" -> if (bn) {
                "Install unknown apps (REQUEST_INSTALL_PACKAGES): GitHub থেকে ডাউনলোড করা নতুন Termux APK ইনস্টল করতে ATON-এর জন্য 'Allow from this source' চালু করুন। Android সবসময় ইনস্টলের আগে আপনার নিশ্চিতকরণ চাইবে।"
            } else {
                "Install unknown apps (REQUEST_INSTALL_PACKAGES): Enable 'Allow from this source' for ATON CODE to launch the downloaded Termux APK installer. Android will always ask you to confirm installation."
            }
            else -> "Unknown permission key '$permissionKey'. Supported keys: storage_all_files, notifications, battery, termux_run_command, install_unknown_apps."
        }
    }
}
