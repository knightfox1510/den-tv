package com.gathin.tvhome;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * The voice's own lines (DenVoice), by moment. {greet}, {name}, {addr}, {,addr}, {app}, {mins} and {time} are filled
 * in when said. "_hi" pools are Hindi, used when the person's language is Hindi. The Fan Hub adds fresh lines from
 * Gemini on top of these when there is a key.
 */
final class DenVoiceLines {
    private DenVoiceLines() {}

    static List<String> get(String pool) {
        List<String> l = POOLS.get(pool);
        return l == null ? Collections.emptyList() : l;
    }

    static final Map<String, List<String>> POOLS = Map.ofEntries(
            Map.entry("wake", List.of(
                    "{greet}{,addr}. All systems are up.",
                    "{greet}, {name}. The screen is warm and ready.",
                    "{greet}{,addr}. Good to see you again.",
                    "Welcome back{,addr}. It's {time}.",
                    "{greet}{,addr}. Everything is running smoothly.",
                    "Systems online. {greet}, {name}.",
                    "{greet}{,addr}. Shall we find something good?",
                    "Ah, {name}. {greet}. I kept the sofa warm.",
                    "{greet}{,addr}. Power is stable, Wi-Fi is happy, and so am I.",
                    "{greet}. It's {time}, and the remote is all yours{,addr}.",
                    "Back online{,addr}. What are we watching?",
                    "{greet}, {name}. I have been expecting you.",
                    "Hello again{,addr}. The big screen reporting for duty.",
                    "{greet}{,addr}. All lights green.")),
            Map.entry("boot", List.of(
                    "All systems online. {greet}, {name}.",
                    "Start-up complete. {greet}{,addr}.",
                    "Systems check complete. Everything is in order{,addr}.",
                    "Powered up and ready. {greet}, {name}.",
                    "Good to be back online. {greet}{,addr}.",
                    "Boot sequence complete. What shall we watch{,addr}?")),
            Map.entry("welcome", List.of(
                    "Welcome home, {name}.",
                    "Welcome home, {name}. I saw you come in.",
                    "Ah, {name}. Welcome home.",
                    "{greet}, {name}, and welcome home.",
                    "Welcome back, {name}. The house missed you.")),
            Map.entry("welcome_hi", List.of(
                    "घर पर स्वागत है, {name}।",
                    "{greet}, {name}। घर पर स्वागत है।")),
            Map.entry("boot_hi", List.of(
                    "सभी सिस्टम तैयार हैं। {greet}, {name}।",
                    "स्टार्ट-अप पूरा हुआ। {greet}{,addr}।")),
            Map.entry("open", List.of(
                    "{app}. Good choice{,addr}.",
                    "Opening {app}. Enjoy.",
                    "{app} it is.",
                    "{app}. I'll be here if you need me.",
                    "Right away{,addr}. {app}.",
                    "{app}. Excellent taste, as always.",
                    "Launching {app}. Popcorn optional.",
                    "{app}. Let's see what's new.",
                    "On it{,addr}.",
                    "{app}. Try not to stay up too late.",
                    "{app}. Bold choice for a {day}.")),
            Map.entry("open_youtube", List.of(
                    "YouTube again. I'll pretend it's research.",
                    "YouTube. Just one video, I'm sure.",
                    "YouTube{,addr}. The rabbit hole awaits.",
                    "YouTube. Highlights first, I assume.",
                    "Opening YouTube. I'll count the 'one more videos'.")),
            Map.entry("open_netflix", List.of(
                    "Netflix. Bold choice for tonight.",
                    "Netflix{,addr}. Shall I hold your calls?",
                    "Netflix. Twenty minutes of choosing, then the same show again?",
                    "Netflix. Settle in.")),
            Map.entry("open_sport", List.of(
                    "Sport. May your team win{,addr}.",
                    "Opening {app}. Fingers crossed.",
                    "{app}. I'll keep the nerves in check.",
                    "Match time{,addr}. Let's go.")),
            Map.entry("open_music", List.of(
                    "{app}. Turn it up{,addr}.",
                    "Music. Excellent. The room needed it.",
                    "{app}. I'd dim the lights, but I can't. Yet.")),
            Map.entry("open_prime", List.of(
                    "Prime Video. Something good, I hope.",
                    "Prime Video{,addr}. Enjoy the show.")),
            Map.entry("open_settings", List.of(
                    "Settings. Careful in there{,addr}.",
                    "Settings. Please don't switch me off.")),
            Map.entry("back", List.of(
                    "Welcome back{,addr}. {mins} well spent.",
                    "Back to base. {mins} on {app}.",
                    "Welcome back. I missed you{,addr}.",
                    "Home again. What next?",
                    "{mins} of {app}. Not bad{,addr}.",
                    "And we're back. Anything else{,addr}?",
                    "Welcome home. The tiles are exactly where you left them.")),
            Map.entry("back_quick", List.of(
                    "That was quick. Nothing worth watching?",
                    "Back already{,addr}?",
                    "Changed your mind? Fair enough.",
                    "A short visit. I understand.")),
            Map.entry("back_long", List.of(
                    "{mins}. A personal best{,addr}.",
                    "Welcome back. {mins}. Perhaps some water?",
                    "{mins} on {app}. Impressive dedication{,addr}.",
                    "Back after {mins}. Stretch your legs{,addr}.")),
            Map.entry("night", List.of(
                    "Goodnight{,addr}. Sleep well.",
                    "Shutting down. Goodnight, {name}.",
                    "Goodnight{,addr}. Same time tomorrow?",
                    "Powering down. Try to sleep before the highlights{,addr}.",
                    "Goodnight. I'll keep the lights warm.",
                    "Off you go{,addr}. Sweet dreams.")),
            Map.entry("wake_hi", List.of(
                    "{greet}{,addr}। सब कुछ तैयार है।",
                    "{greet}, {name}। आपका स्वागत है।",
                    "{greet}{,addr}। आज क्या देखेंगे?",
                    "फिर से स्वागत है{,addr}। अभी {time} बजे हैं।")),
            Map.entry("open_hi", List.of(
                    "{app}। बढ़िया चुनाव{,addr}।",
                    "{app} खोल रहा हूँ। मज़े कीजिए।",
                    "ज़रूर{,addr}। {app}।")),
            Map.entry("back_hi", List.of(
                    "वापसी पर स्वागत है{,addr}।",
                    "{app} पर {mins}। बढ़िया{,addr}।",
                    "घर वापस। अब क्या देखेंगे?")),
            Map.entry("back_quick_hi", List.of(
                    "इतनी जल्दी वापस{,addr}?",
                    "कुछ पसंद नहीं आया?")),
            Map.entry("back_long_hi", List.of(
                    "{mins}! थोड़ा आराम कर लीजिए{,addr}।",
                    "{app} पर {mins}। थोड़ा पानी पी लीजिए।")),
            Map.entry("night_hi", List.of(
                    "शुभ रात्रि{,addr}। अच्छी नींद लीजिए।",
                    "शुभ रात्रि, {name}। कल मिलते हैं।"))
    );
}
