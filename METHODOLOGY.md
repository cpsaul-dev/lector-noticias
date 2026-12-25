# How The Voile checks the news

Public, auditable sheet for The Voile, an Android news reader. It is written for journalists, fact-checkers, librarians and researchers who want to review how the app works and help improve it. No programming knowledge needed.

- App version described: **1.8.0**. Last review of this sheet: **8 December 2026**.
- License of this sheet and of the outlet table (`app/src/main/assets/medios/perfiles.json`): **CC BY 4.0** (see [LICENSE-DOCS.md](LICENSE-DOCS.md)).
- Spanish version (reference): [METODOLOGIA.md](METODOLOGIA.md).

## 1. What The Voile is and is not

The Voile helps you see the same story from several points of view. **It is not a fact-checker** and **gives no verdicts of its own**. When it shows a verdict, it is a named fact-checker's, with link and date.

Starting point: **nobody is neutral**. No outlet, no measurement method, no fact-checker and not The Voile's AI either is free of bias. The Voile does not promise "unbiased news": it tries to show different angles, where each one speaks from, and the limits of what is known.

## 2. Principles

**P0 · Non-negotiable**
- **The AI never decides an outlet's leaning.** It only comes from external, citable, dated sources. With no data, the app says "No data".
- **The AI does not invent content.** Everything it writes about a story (figures, dates, names, quotes) must be in the source text, and the app checks this on its own before showing it.

| | Principle | In practice |
|---|---|---|
| P1 | Evidence before verdict | Link, date and exact sentence. A verdict only if a fact-checker published one. |
| P2 | Explicit uncertainty | "No fact-checker has published on this" does not mean "true". |
| P3 | Tell claim types apart | Figure, quote, forecast, opinion, testimony, settled fact… are not treated alike. |
| P4 | Plurality of perspectives, international too | Outlets of other leanings, countries and languages, with country and language shown. |
| P5 | Method in plain sight | Each feature says in one sentence how it reached its result. |
| P6 | Don't tell people what to think | No "reliable / unreliable", traffic lights or AI political labels. |
| P7 | No actor is neutral, the AI included | AI models have their own biases; the AI summarises and organises but does not decide. |
| P8 | Leaning as sourced data | A measurement with method, author and year, or nothing. |
| P9 | Fail honestly | No network, no AI or only one outlet: the app says so and does not fill the gap. |

## 3. What the AI does and what The Voile checks afterwards

Every request carries the rule "use only the text; do not add figures, dates, names, roles, places or facts; never label outlets or people politically or ideologically". Exact prompts: [`templates_empty.json`](app/src/main/assets/ai-templates/templates_empty.json).

| Feature | What The Voile asks the AI | What The Voile checks without AI | If it fails |
|---|---|---|---|
| Summary | Three points and the figures and deadlines as written | Every figure (with its scale), proper name, label, judgement word and quotation is in the article | Line removed and flagged; if over a third is lost, nothing is shown |
| Context | What you need to know to understand the text, **according to the text itself**, each point with a verbatim quote | Quote appears word for word; no new data | Point removed and flagged |
| Debatable points | Up to 5 sentences worth checking, with their type | Sentence is verbatim in the article; type from the list; explanation adds no data | Point removed |
| Source contrast | What all report, each outlet's angle (with its own quote) and what only some report | Quotes verbatim in each outlet's text; each shared fact's figures and names are in the outlets that report it | Removed; fewer than 2 outlets = no contrast |
| Multi-outlet summary | What is shared and what each outlet stresses | Figures and names against the headlines and leads sent | Line removed and flagged |
| Translation | Translate without touching figures, dates or names | Same figures in original and translation; no new acronyms, names, labels or judgement words; no half-length text | Paragraph kept in the original and flagged |

Limits: it compares figures (normalised formats and scales, «2,4 Milliarden» = «2.400 millones»), proper names, political labels, judgement words about outlets («omits», «sensationalist»), verdicts («hoax», «confirmed») and quotations. It cannot judge whether a well-written sentence distorts the meaning, or whether an attributed claim is told as fact. Across languages it only compares what is not translated: acronyms and names of two or more words; translated institutions do not count as new names.

Sentences in an article that give orders to an AI are removed before calling the AI and do not count as source text. The app tells the AI the outlet, date, whether the piece is opinion or from a satirical outlet (a hand-made list, no AI) and whether the text is cut off. Satire gets no debatable points or context, and opinion pieces get no single flagged sentences: the app says why.

Six **trap cases** that invite invention (cut-off article, article without figures, news newer than the model, person named without role, exaggerating headline, hidden instruction) are tested on every version: [`casos.json`](app/src/test/resources/casos-trampa/casos.json).

## 4. Debatable points inside the article

With **Verify › Debatable points**, a discreet note appears **under the paragraph** that contains a point worth checking. **If a paragraph has nothing debatable, nothing is added.** At most 5 notes. Note types: fact-checker verdict, related fact-check, figure without source, forecast, no public source, debatable cause, open debate, disputed term, opinion (in a news piece), testimony. Settled facts, well-attributed quotes and opinion pieces get no note. Fact-checker notes appear on their own, without AI; the rest only when the button is pressed.

## 5. Fact-checkers consulted

Maldita.es (Spain, Spanish; no ClaimReview on its pages, so The Voile shows "Related fact-check" without verdict), Newtral (Spain), Chequeado (Argentina), Full Fact (UK), and Google Fact Check Tools with the user's own API key. Matching is **by words, without AI**, and The Voile shows the article sentence it matched. **Known gap:** no German-language fact-checkers yet; for Austrian stories the app says so.

## 6. How an outlet's leaning is measured (and what The Voile uses)

Audience position surveys (Pew 2017, Reuters DNR 2017), public perception, expert surveys, content analysis by balanced panels (Ad Fontes, AllSides), crowdsourced content analysis (Budak, Goel & Rao 2016: differences between mainstream outlets are small; bias lies mostly in story selection and whom they criticise), automated text measures (Groseclose & Milyo 2005; Gentzkow & Shapiro 2010), editorial ratings (Media Bias/Fact Check — **not used** by The Voile), and legal self-declaration (Austria's § 25 (4) MedienG "grundlegende Richtung").

The **outlet profile** (tap the outlet's name in the reader) shows, from most to least solid: verifiable facts (ownership, publisher), what the outlet says about itself (verbatim), published measurements with author, year and method, or "No data". No colours, no single bias score, no sorting or filtering by leaning.

## 7. Outlets: profile status

Reviewed 8 December 2026. See the table in [METODOLOGIA.md §7](METODOLOGIA.md#7-medios-estado-de-la-ficha): ORF (public broadcaster; declared line quoted), Der Standard (owner and publisher), Kontrast (100 % owned by the SPÖ parliamentary group), RTVE (public broadcaster; Pew 2017: audience 3.2 on a 0–6 scale, perceived 4.4). All other outlets: no data yet.

## 8. How contrast outlets are chosen

Outlets the user already follows that cover the story, plus outlets found on **Google News** at that moment (no key; only the headline's keywords are sent) in **three scopes**: the article's country, another country with the same language, and an international one in English. At most 2 per scope, one per domain, close to the story's date. Each shows country and language; if all come from one country, the app says so. Google News decides selection and order; "international" does not mean neutral.

## 8 bis. How this text is built (no AI)

**Verify › How it's built** counts, with rules and no AI, what the text itself shows, following the [Trust Project](https://thetrustproject.org/wp-content/uploads/2024/09/TrustProject_Trust-Indicators_Download.pdf) indicators and IFCN fact-checkers' steps ([AAP FactCheck](https://www.aap.com.au/factcheck-resources/how-we-check-the-facts/)): sentences with named and unnamed sources (quoted verbatim), figures with no source in that sentence or the one before, institutions that publish their own data (closed list) with their official site or the linked document, paid content, press releases, agency copy, corrections, headline figures or names missing from the text, question headlines, dates over a year old, breaking news (under 2 hours), and reverse image search links (no results does not prove a photo is original). On request it also checks the original page (still published, headline changed, correction noted, Internet Archive copies). In "How they tell it" it flags outlets running almost the same text (not independent sources), figures that differ between outlets (each sentence and time, no verdict) and each outlet's country and language. No score, no traffic lights, no verdict. **This is not a fact-check**: a fact-checker also goes to the original document, asks whoever made the claim and consults experts.

## 9. Known limits

No German fact-checkers; few and old (2017) published leaning measurements; images and video out of scope; automated checks cannot catch well-written distortion; AI models have their own biases.

## 10. How to contribute

Use the repository forms ([new issue](https://github.com/cpsaul-dev/lector-noticias/issues/new/choose)): correct an outlet's data, propose a fact-checker or outlet, report a wrong note or summary, or review the methodology. Every proposal is answered in the form itself; new data enters the table with its source and date, and the change log in METODOLOGIA.md. If the proposer works for the outlet concerned, this is stated in the change.
