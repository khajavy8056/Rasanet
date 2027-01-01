package com.rasanet.vpn

/**
 * Who made RasaNet, and how to reach them.
 *
 * ## This file is the only place the About page reads from
 *
 * Everything below is a placeholder holding the *shape* of the real thing. To put
 * the actual details live, edit the constants in this object and nothing else —
 * the About screen builds its name, tagline, bio, chips and three contact rows
 * from these fields, so there is no second copy to keep in sync.
 *
 * ## Why the wording matters
 *
 * The About page has a job beyond politeness: it is the page that has to turn an
 * anonymous APK into a person a stranger might hire. So the fields are not
 * decorative — [headline] is the one line a visitor reads before deciding, [bio]
 * is the paragraph that has to sound like a human being rather than a feature
 * list, and [skills] is what a client scans for the word they need. Keep them
 * short, specific and true.
 *
 * ## Replacing the placeholders
 *
 * | field        | what to put there                                   |
 * |--------------|-----------------------------------------------------|
 * | [displayName]| the name to show — a person's name, or a studio      |
 * | [handle]     | Telegram handle without the `@`                      |
 * | [email]      | a real, monitored address                            |
 * | [githubUser] | GitHub username (the profile URL is derived from it) |
 * | [headline]   | one line, ideally under 60 characters                |
 * | [bio]        | 2–4 sentences, first person                          |
 * | [bioFa]      | the same in Persian, or empty to fall back to [bio]  |
 * | [skills]     | 4–8 short tags                                       |
 *
 * Set [placeholders] to false once the four contact fields are real. While it is
 * true, the About page prints a quiet "placeholder" line (debug builds only) so
 * a test APK can never be mistaken for the finished one.
 */
object BrandProfile {

    /** True until the contact fields below are the real ones. */
    const val placeholders = true

    const val displayName = "Your Name"
    const val handle = "your_handle"
    const val email = "you@example.com"
    const val githubUser = "your-github"

    const val headline = "Android · Networking · Interface design"

    const val bio = "I build Android apps end to end — the native interface, the " +
        "networking underneath it, and the release pipeline that ships it. RasaNet is " +
        "the one I keep coming back to: a client that has to stay fast and honest on " +
        "lines that are neither."

    const val bioFa = "اپلیکیشن‌های اندروید را از صفر تا انتشار می‌سازم؛ رابط کاربری بومی، " +
        "لایهٔ شبکه زیرش و خط انتشار نسخه. راسانت همان چیزی است که هر بار به آن برمی‌گردم: " +
        "کلاینتی که باید روی خطوطی که نه سریع‌اند نه ساده، سریع و صادق بماند."

    /** Short tags — what a client scans for. */
    val skills = listOf("Kotlin", "Android", "VPN / Networking", "UI & Motion", "Python", "CI/CD")

    val telegramUrl: String get() = "https://t.me/$handle"
    val emailUrl: String get() = "mailto:$email"
    val githubUrl: String get() = "https://github.com/$githubUser"

    /** The line under the name on the About hero. */
    fun headlineFor(): String = headline

    /** Bio in the user's language. */
    fun bioFor(language: String): String = if (language == "fa" && bioFa.isNotBlank()) bioFa else bio
}
