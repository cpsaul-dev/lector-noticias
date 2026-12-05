# Language Learning Mode — Phase 0 Discovery, Audit & ADRs (`Pulse`)

## 1. Existing Infrastructure Audit
- **App:** Pulse (`dev.cpsaul.noticias`), `minSdk = 34`, `targetSdk = 37`, Compose + Material 3 Expressive, Room (`NewsDatabase` v3, `exportSchema = true`), WorkManager (`PeriodicSyncWorker`), `SharedPreferences` (`AppPreferences`).
- **AI Integrations:**
  - `CompositeAiConnector` dispatches `AiSourceMode { AIHUB, CHATGPT_OAUTH, DISABLED }`.
  - `DefaultAiHubConnector` wraps `dev.cpsaul.conectoria:client:1.9.0` (`NucleoIaClient`). Previously `executeTask` only returned plain `String` without streaming `ChatEvent`, `JsonSchema`, `modelId`, `usage`, or typed `NucleoIaException` codes.
  - `ChatGptResponsesConnector` uses OpenAI Responses API (`/v1/responses`) with `store: false`, `stream: true`, PKCE OAuth (`ChatGptOAuthManager`), and model fallback (`gpt-6-luna`, `gpt-5.6-luna`, `gpt-6.1-sol`, `gpt-5.4-mini`, `gpt-5-mini`).
- **Reader:** `ArticleDetailScreen` + `MarkdownArticleBody` renders one `Text` block per Markdown paragraph without `SelectionContainer`, making paragraph-level `AnnotatedString` + `TextLayoutResult.getOffsetForPosition` clean and conflict-free.
- **Sources & Copyright:** `FeedCatalog` includes ES, EN, and Austrian (`de`) sources (*ORF.at News*, *Der Standard*, *Die Presse*, *Kurier*). Each source carries a `transformationAllowed` policy flag; variants are stored locally only and never redistributed.

## 2. Initial Supported Languages Matrix (v1)
| Language | Code | Tokenisation | Frequency List | Offline TTS |
| :--- | :--- | :--- | :--- | :--- |
| Spanish | `es` | ICU `BreakIterator` | `assets/freq/es.txt` | Android System TTS (offline preferred) |
| English | `en` | ICU `BreakIterator` | `assets/freq/en.txt` | Android System TTS (offline preferred) |
| German | `de` | ICU `BreakIterator` + compound lookup | `assets/freq/de.txt` | Android System TTS (`de-DE` / `de-AT` only if verified) |
| French | `fr` | ICU `BreakIterator` (elision-aware) | `assets/freq/fr.txt` | Android System TTS (offline preferred) |

## 3. Architecture Decision Records (ADRs)
- **ADR-01 (Text Selection):** Paragraph-level `AnnotatedString` with `TextLayoutResult.getOffsetForPosition` for single-tap word lookup and long-press sentence selection, plus TalkBack `customActions` ("Look up word / Explain sentence").
- **ADR-02 (Dual-Database Separation):** Keep reusable caches (`article_variants`, `lexical_request_cache`, `lexical_entries`, `audio_cache_index`) in `NewsDatabase` (`pulso_news.db`), and personal learning data (`learning_profiles`, `vocabulary_knowledge`, `vocabulary_context`, `review_cards`, `review_events`, `reading_sessions`) in a separate `LearningDatabase` (`learning.db`, `exportSchema = true`) with zero cross-DB foreign keys so cache clearing never touches learning history.
- **ADR-03 (TTS & Licensing Gate):** Phase 4 uses Android System TTS (`android.speech.tts.TextToSpeech`) preferring installed offline voices inside a `MediaSessionService` (`foregroundServiceType="mediaPlayback"`), avoiding GPL-3 `espeak-ng` / Piper redistribution conflicts with EUPL-1.2 dual licensing until legal sign-off.
- **ADR-04 (Prompt Injection & Redaction):** Use per-call nonce delimiters (`<<<DATO-{nonce}>>>...<<<FIN-{nonce}>>>`) neutralizing `<<<`/`>>>` and stripping `\p{Cf}` invisible format characters. Public article text is not redacted during translation/adaptation so numeric/date integrity validation remains exact.
- **ADR-05 (LinguisticAiConnector):** Add `LinguisticAiConnector` alongside `AIHubConnector` supporting `ResponseFormat.JsonSchema`, streaming `AiProgress`, `modelId` + `Origin`, `Usage`, typed error propagation, request deduplication, and single retry on `INVALID_OUTPUT` when `noCloud` is true.

## 4. Scientific Foundation & Product Assumptions
- **Evidence-based:** Spaced repetition (Cepeda et al., 2006), active recall (Roediger & Karpicke, 2006), extensive reading (Nakanishi, 2015), lexical glossing (Abraham, 2008), read-while-listening & bimodal input (Brown et al., 2008; Webb & Chang, 2012; Vanderplank; Winke et al., 2010; Montero Perez et al., 2014). *All citations must be manually verified against DOI before external publication.*
- **Product assumptions (unproven defaults):** FSRS default retention 90 %, 5-item review sessions, consolidation threshold (`stability >= 21.0` days and `>= 3` successful reviews without recent lapse), progressive L1 fading in Bimodal mode.

## 5. Open Questions for AiHub PM
1. Confirm Pulse (`dev.cpsaul.noticias`) authorization in AiHub's caller allowlist.
2. Confirm local model JSON-Schema reliability for `aprender_palabra` / `aprender_frase` on target Honor hardware.
3. Confirm whether dedicated `DataCategory` tags are desired for reading history.
