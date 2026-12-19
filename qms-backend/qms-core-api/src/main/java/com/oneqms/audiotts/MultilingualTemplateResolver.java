package com.oneqms.audiotts;

import java.util.Map;
import java.util.Set;

/**
 * 2-Clause Natural Prosody templates for the 6 launch languages (EN, TA, HI, ML, TE, KN)
 * with unrestricted extensibility and guaranteed Zero-Error English ("en") Fallback (DEC-04, GAP-03).
 */
public final class MultilingualTemplateResolver {

    public record TwoClausePrompt(
        String resolvedLanguage,
        String clause1Token,
        String clause2Counter
    ) {}

    private record TemplatePair(String clause1, String clause2) {}

    private static final Map<String, TemplatePair> LAUNCH_TEMPLATES = Map.of(
        "en", new TemplatePair("Token number {token},", "please proceed to {counter}."),
        "ta", new TemplatePair("டோக்கன் எண் {token},", "தயவுசெய்து {counter} க்கு செல்லவும்."),
        "hi", new TemplatePair("टोकन संख्या {token},", "कृपया {counter} पर जाएं."),
        "ml", new TemplatePair("ടോക്കൺ നമ്പർ {token},", "ദയവായി {counter} ലേക്ക് പോകുക."),
        "te", new TemplatePair("టోకెన్ నంబర్ {token},", "దయచేసి {counter} వద్దకు వెళ్ళండి."),
        "kn", new TemplatePair("ಟೋಕನ್ ಸಂಖ್ಯೆ {token},", "ದಯವಿಟ್ಟು {counter} ಗೆ ಹೋಗಿ.")
    );

    private MultilingualTemplateResolver() {}

    public static Set<String> launchLanguages() {
        return LAUNCH_TEMPLATES.keySet();
    }

    public static TwoClausePrompt resolve(String requestedLanguage, String tokenNumber, String counterLabel) {
        String lang = (requestedLanguage == null || requestedLanguage.isBlank())
            ? "en"
            : requestedLanguage.trim().toLowerCase();
        TemplatePair pair = LAUNCH_TEMPLATES.get(lang);
        if (pair == null) {
            lang = "en";
            pair = LAUNCH_TEMPLATES.get("en");
        }
        String safeToken = tokenNumber != null ? tokenNumber : "";
        String safeCounter = (counterLabel != null && !counterLabel.isBlank()) ? counterLabel : "Counter";
        return new TwoClausePrompt(
            lang,
            pair.clause1().replace("{token}", safeToken),
            pair.clause2().replace("{counter}", safeCounter)
        );
    }
}
