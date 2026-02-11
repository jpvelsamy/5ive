# System of Record — Domain-Driven Design

## 1. Overview

This document defines the **System of Record** domain model for 5ive's financial document extraction pipeline. The model is designed using Domain-Driven Design (DDD) principles, where every concept reflects the language and structure of financial statements — not the mechanics of extraction.

The System of Record is the **curated, domain-centric output** of the pipeline. It is distinct from the **Source of Truth** (the raw extraction record that preserves page-level fidelity). The Source of Truth feeds the System of Record; both are first-class outputs.

### Design Principles

1. **No primitive strings for extracted data.** Every value is a `DomainField` containing `List<FieldObservation>`. This applies universally — company name, jurisdiction, monetary balances, lease terms.
2. **Multi-valued by default.** A field extracted from 3 pages produces 3 observations, each with full provenance (page, section, synonym, confidence). One is voted preferred.
3. **Year as a first-class composition object.** Reporting periods are not string suffixes on key names (`_2024`) but `ReportingPeriod` objects with a natural key, containing all period-specific data.
4. **Domain-typed structure.** Sections are named after financial statement components ("Changes in Equity", "Lease Liabilities"), not generic containers. Tables become `FinancialSchedule` with semantic types (MOVEMENT, AGING, RECONCILIATION).
5. **Provenance everywhere.** Every observation traces back to source page, source section, and the original synonym (key name as the VLM extracted it).

---

## 2. Aggregate Root

```
FinancialStatement                                    (Aggregate Root)
 ├── identity: EntityIdentity
 ├── reportingPeriods: List<ReportingPeriod>
 ├── sections: List<FinancialSection>
 └── auditInfo: AuditInfo                             (nullable)
```

The `FinancialStatement` is the aggregate root. It owns all identity metadata, reporting periods, financial sections, and audit information. A single pipeline run produces one `FinancialStatement` per source document.

---

## 3. Core Value Objects

### 3.1 FieldObservation — The Atomic Unit

Every piece of extracted data in the system is represented as a `FieldObservation`. There are no raw primitive strings for extracted values anywhere in the model.

```
FieldObservation
 ├── value: String                    "37,900,997"
 ├── sourcePage: int                  10
 ├── sourceSection: String            "Note 13 - Lease Liabilities"
 ├── synonym: String                  "total_lease_liabilities_2024"
 ├── confidence: double               0.95
 ├── preferred: boolean               true/false (voted most preferred)
 └── extractedAt: Instant             2026-02-10T18:49:14Z
```

| Field | Purpose |
|-------|---------|
| `value` | The actual extracted text or number |
| `sourcePage` | 1-indexed page where this observation was found |
| `sourceSection` | Human-readable section name on that page |
| `synonym` | The original key name as the VLM extracted it — preserves the mapping from raw extraction to canonical name |
| `confidence` | 0.0–1.0 extraction confidence from the VLM or classifier |
| `preferred` | Voting flag — exactly one observation per `DomainField` should be preferred |
| `extractedAt` | Timestamp for audit trail |

### 3.2 DomainField — Multi-Valued Container

```
DomainField
 ├── canonicalName: String            "total_lease_liabilities"
 ├── displayLabel: String             "Total Lease Liabilities"
 ├── fieldType: FieldType             MONETARY
 ├── observations: List<FieldObservation>   (1..* — always a list)
 └── bestObservation: FieldObservation      (→ the preferred observation)
```

`DomainField` is the universal container for any extracted value. It is always multi-valued, even when there is only one observation. The `bestObservation` is a convenience reference to the observation with `preferred: true`.

**Invariant:** Exactly one observation in the list must have `preferred = true`. The `bestObservation` must point to that observation.

### 3.3 FieldType Enum

```
FieldType:
  MONETARY       Numeric amounts in the reporting currency (e.g., "37,900,997")
  PERCENTAGE     Rates and ratios expressed as percentages (e.g., "5% to 6.75%")
  TEXT           Free-form descriptive text (e.g., "from 10 to 15 years")
  DATE           Dates and date ranges (e.g., "DECEMBER 31, 2024")
  RATIO          Numeric ratios not expressed as percentages (e.g., "1.5x")
  IDENTIFIER     Names, codes, registration numbers (e.g., "STATE OF KUWAIT")
```

---

## 4. Entity Identity

All identity fields are multi-valued `DomainField` instances. A company name appearing on 5 pages produces 5 observations — possibly with slight variations — and one is voted preferred.

```
EntityIdentity
 ├── companyName: DomainField              (multi-valued)
 ├── jurisdiction: DomainField             (multi-valued)
 ├── currency: DomainField                 (multi-valued)
 ├── documentType: DomainField             (multi-valued)
 └── additionalIdentifiers: List<DomainField>   (flexible — stock exchange, registration, etc.)
```

### Example: Company Name

```
companyName:
  canonicalName: "company_name"
  displayLabel: "Company Name"
  fieldType: IDENTIFIER
  observations:
    - value: "AL-MAZAYA HOLDING COMPANY - K.S.C. (PUBLIC) AND ITS SUBSIDIARIES"
      sourcePage: 1
      sourceSection: "Cover Page"
      synonym: "company_name"
      confidence: 0.99
      preferred: true          ← voted: most complete form, from cover page

    - value: "AL-MAZAYA HOLDING COMPANY - K.S.C. (PUBLIC)"
      sourcePage: 4
      sourceSection: "Notes Header"
      synonym: "Company Name"
      confidence: 0.90
      preferred: false          ← shorter form, missing "AND ITS SUBSIDIARIES"

    - value: "AL-MAZAYA HOLDING COMPANY - K.S.C. (PUBLIC) AND ITS SUBSIDIARIES"
      sourcePage: 8
      sourceSection: "Statement of Changes in Equity"
      synonym: "Company Name"
      confidence: 0.95
      preferred: false          ← same value as preferred, different source
```

### Example: Jurisdiction

```
jurisdiction:
  canonicalName: "jurisdiction"
  displayLabel: "Jurisdiction"
  fieldType: IDENTIFIER
  observations:
    - value: "STATE OF KUWAIT"
      sourcePage: 1
      sourceSection: "Cover Page"
      synonym: "state"
      confidence: 0.98
      preferred: true

    - value: "Kuwait"
      sourcePage: 3
      sourceSection: "Auditor's Report"
      synonym: "country"
      confidence: 0.85
      preferred: false          ← less formal form
```

---

## 5. Reporting Periods

Reporting periods are first-class composition objects with the `year` field serving as natural key. The year is the only true primitive in the model — it is system-assigned during period detection, not directly extracted.

```
ReportingPeriod
 ├── year: String ← natural key       "2024", "2023", "opening_2023"
 ├── periodLabel: DomainField          (multi-valued)
 └── periodDate: DomainField           (multi-valued)
```

### Period Naming Convention

| Natural Key | Meaning | Example Label |
|-------------|---------|---------------|
| `"2024"` | End of reporting year | "Year ended December 31, 2024" |
| `"2023"` | End of comparative year | "December 31, 2023" |
| `"opening_2023"` | Opening balance of comparative year | "January 1, 2023" |

### Example

```
reportingPeriods:
  - year: "2024"
    periodLabel:
      observations:
        - value: "FOR THE YEAR ENDED DECEMBER 31, 2024"
          sourcePage: 1, synonym: "period", preferred: true
        - value: "DECEMBER 31, 2024"
          sourcePage: 8, synonym: "period_ending", preferred: false
    periodDate:
      observations:
        - value: "DECEMBER 31, 2024"
          sourcePage: 1, synonym: "date", preferred: true

  - year: "2023"
    periodLabel:
      observations:
        - value: "December 31, 2023"
          sourcePage: 8, synonym: "period_label", preferred: true

  - year: "opening_2023"
    periodLabel:
      observations:
        - value: "January 1, 2023"
          sourcePage: 8, synonym: "balance_date", preferred: true
```

---

## 6. Financial Sections

Sections are the primary organizing unit. Each maps to a recognizable financial statement component.

```
FinancialSection
 ├── name: String                      (canonical — system-assigned)
 ├── sectionType: SectionType
 ├── noteNumber: Integer               (nullable)
 ├── sourcePages: List<Integer>
 ├── sectionFields: List<DomainField>  (period-independent fields)
 ├── periodData: Map<String, PeriodSnapshot>   (keyed by year natural key)
 ├── schedules: List<FinancialSchedule>
 └── narratives: List<Narrative>
```

### 6.1 SectionType Enum

```
SectionType:
  PRIMARY_STATEMENT    Balance Sheet, Income Statement, Changes in Equity, Cash Flow
  NOTE                 Numbered notes to the financial statements
  AUDITOR_REPORT       Independent auditor's report
  DISCLOSURE           Other disclosures (related parties, contingencies, etc.)
```

### 6.2 Section Name

The `name` field is the only non-multi-valued string in the model for a deliberate reason: it is a **canonical label assigned by the system** (via LLM or rule engine during section discovery), not a directly extracted value. It serves as the human-readable identifier for the section.

Examples: "Changes in Equity", "Lease Liabilities", "Trade Receivables & Expected Credit Loss", "Independent Auditor's Report", "Properties Held for Trading"

### 6.3 Period-Independent vs Period-Specific Fields

Fields that have no year dimension live in `sectionFields`. Fields that vary by reporting period live inside `periodData`.

```
sectionFields:  (period-independent)
  - canonicalName: "average_lease_term"
    fieldType: TEXT
    observations:
      - value: "from 10 to 15 years", sourcePage: 10, preferred: true

  - canonicalName: "average_effective_borrowing_rate"
    fieldType: PERCENTAGE
    observations:
      - value: "5% to 6.75%", sourcePage: 10
        synonym: "average_effective_borrowing_rate_2024", preferred: true
      - value: "5% to 6.75%", sourcePage: 10
        synonym: "average_effective_borrowing_rate_2023", preferred: false
```

### 6.4 PeriodSnapshot

Groups all period-specific fields for a single section and year.

```
PeriodSnapshot
 ├── period: ReportingPeriod ← reference by natural key
 └── fields: List<DomainField>
```

---

## 7. Financial Schedules (Domain-Typed Tables)

Raw extracted tables are promoted to `FinancialSchedule` objects with domain semantics.

```
FinancialSchedule
 ├── title: String                     "Lease Liabilities Movement"
 ├── scheduleType: ScheduleType
 ├── lineItems: List<LineItem>
 ├── sourcePages: List<Integer>
 └── sourceObservations: List<FieldObservation>
```

### 7.1 ScheduleType Enum

```
ScheduleType:
  MOVEMENT          Opening → additions → disposals → closing (e.g., lease liabilities)
  AGING             Bucketed analysis by time period (e.g., ECL aging)
  RECONCILIATION    Two-sided reconciliation (e.g., tax reconciliation)
  COMPARISON        Side-by-side comparison across periods or categories
  BALANCE           Point-in-time snapshot (e.g., balance sheet extract)
```

### 7.2 LineItem

Each row in a schedule. Cell values are multi-valued `DomainField` instances keyed by column identifier.

```
LineItem
 ├── label: String                     "Balance at beginning of year"
 ├── values: Map<String, DomainField>  (column key → multi-valued field)
 ├── isTotal: boolean
 └── indent: int                       (nesting level, 0 = top-level)
```

The map key is a column identifier: a year natural key for period-based schedules (e.g., `"2024"`, `"2023"`) or a bucket label for aging schedules (e.g., `"< 30 days"`, `"31-60 days"`).

### 7.3 Example: Lease Liabilities Movement Schedule

```
FinancialSchedule:
  title: "Lease Liabilities Movement"
  scheduleType: MOVEMENT
  sourcePages: [10]
  lineItems:
    - label: "Balance at beginning of year"
      isTotal: false, indent: 0
      values:
        "2024":
          observations:
            - value: "30,948,539", sourcePage: 10
              synonym: "Balance at the beginning of the year"
              preferred: true
        "2023":
          observations:
            - value: "26,740,311", sourcePage: 10, preferred: true

    - label: "Additions"
      values:
        "2024": observations: [{value: "-", preferred: true}]
        "2023": observations: [{value: "5,437,161", preferred: true}]

    - label: "Amortization of finance costs"
      values:
        "2024": observations: [{value: "1,584,471", preferred: true}]
        "2023": observations: [{value: "1,483,647", preferred: true}]

    - label: "Payments"
      values:
        "2024": observations: [{value: "(3,554,711)", preferred: true}]
        "2023": observations: [{value: "(2,712,580)", preferred: true}]

    - label: "Rental concessions"
      values:
        "2024": observations: [{value: "(117,500)", preferred: true}]
        "2023": observations: [{value: "-", preferred: true}]

    - label: "Balance at end of year"
      isTotal: true, indent: 0
      values:
        "2024": observations: [{value: "28,860,799", preferred: true}]
        "2023": observations: [{value: "30,948,539", preferred: true}]
```

### 7.4 Example: ECL Aging Analysis Schedule

```
FinancialSchedule:
  title: "ECL Aging Analysis"
  scheduleType: AGING
  sourcePages: [9]
  lineItems:
    - label: "Expected credit loss rate"
      values:
        "< 30 days":   observations: [{value: "11.95%", preferred: true}]
        "31-60 days":  observations: [{value: "21.90%", preferred: true}]
        "61-90 days":  observations: [{value: "32.85%", preferred: true}]
        "91-180 days": observations: [{value: "65.69%", preferred: true}]
        "> 180 days":  observations: [{value: "100%", preferred: true}]

    - label: "Gross carrying amount"
      values:
        "< 30 days":   observations: [{value: "540,301", preferred: true}]
        "31-60 days":  observations: [{value: "369,824", preferred: true}]
        ...
        "Total":       observations: [{value: "4,447,740", preferred: true}]
      isTotal: false

    - label: "Allowances for expected credit loss"
      values:
        "< 30 days":   observations: [{value: "64,560", preferred: true}]
        ...
        "Total":       observations: [{value: "3,433,544", preferred: true}]
      isTotal: true
```

---

## 8. Narratives

Paragraph summaries extracted from text-heavy pages.

```
Narrative
 ├── heading: String             "Equity Movement 2024"
 ├── text: String                "Total equity decreased from 51,430,899..."
 ├── sourcePage: int             8
 └── sourceSection: String       "Statement of Changes in Equity"
```

---

## 9. Audit Information

```
AuditInfo
 ├── auditorName: DomainField        (multi-valued)
 ├── opinion: DomainField            (multi-valued)
 └── keyAuditMatters: List<Narrative>
```

### Example

```
auditInfo:
  auditorName:
    observations:
      - value: "RSM", sourcePage: 1
        synonym: "company_logo", preferred: true
      - value: "RSM Albazie & Co.", sourcePage: 2
        synonym: "auditor_name", preferred: false
  opinion:
    observations:
      - value: "Unqualified", sourcePage: 2
        synonym: "audit_opinion", preferred: true
  keyAuditMatters:
    - heading: "Risk Assessment", sourcePage: 3
      text: "Identifies and assesses risks of material misstatement..."
    - heading: "Internal Control", sourcePage: 3
      text: "Obtains understanding of internal control..."
    - heading: "Going Concern", sourcePage: 3
      text: "Concludes on the appropriateness of management's use..."
    ... (7 more)
```

---

## 10. Complete Al-Mazaya Example

### Sections Identified

| Section Name | Type | Note # | Source Pages | Period Fields | Schedules |
|---|---|---|---|---|---|
| Changes in Equity | PRIMARY_STATEMENT | - | 3, 8 | share_capital, treasury_shares, statutory_reserve, fair_value_reserve, other_reserves, fx_translation, retained_earnings, subtotal, non_controlling_interests, total_equity, profit_for_the_year | - |
| Trade Receivables & ECL | NOTE | 9 | 9 | trade_receivables_gross, trade_receivables_allowances | ECL Aging Analysis |
| Lease Liabilities | NOTE | 13 | 10 | total_lease_liabilities, minimum_lease_payments_within_one_year, minimum_lease_payments_remaining_liability, present_value_minimum_lease_payments, present_value_within_one_year, present_value_remaining_liability, unamortized_future_finance_charge, balance_beginning_of_year, balance_end_of_year | Movement, Presentation |
| Properties Held for Trading | NOTE | - | 4-7 | developed_properties, pledged_properties, properties_held_for_trading | - |
| Independent Auditor's Report | AUDITOR_REPORT | - | 2, 3 | - | - |

### Observation Counts

| Component | Observations |
|---|---|
| EntityIdentity fields | ~12 (company name x3, jurisdiction x2, currency x2, docType x2, etc.) |
| ReportingPeriod labels | ~5 |
| Changes in Equity fields | ~50 (11 fields x 3 periods, multi-page sourcing) |
| Trade Receivables fields | ~4 (2 fields x 2 periods) |
| Lease Liabilities fields | ~20 (9 period fields x 2 periods + 2 section fields) |
| Properties fields | ~6 (3 fields x 2 periods) |
| Schedule line items | ~40 (Movement: 6 rows x 2 cols, Aging: 3 rows x 5 cols, Presentation: 3 rows x 4 cols) |
| Narratives | 14 |
| **Total observations** | **~150+** |

---

## 11. Design Invariants

1. **Every extracted value is a `FieldObservation`.** No extracted data lives as a primitive string. The only primitives are system-assigned identifiers: `FinancialSection.name`, `ReportingPeriod.year`, `FinancialSchedule.title`, `LineItem.label`.

2. **`DomainField` is always multi-valued.** Even single-observation fields use a `List<FieldObservation>` of size 1. This makes the model uniform and eliminates special-casing.

3. **Exactly one preferred observation per `DomainField`.** The `preferred` flag marks the voted winner. `bestObservation` is a convenience reference. Voting logic is external to the model.

4. **`ReportingPeriod.year` is the natural key.** All period-specific data is keyed by this value. The key is system-assigned, not extracted.

5. **Section fields split into period-independent and period-specific.** `sectionFields` holds values without a year dimension (e.g., `average_lease_term`). `periodData` holds values that vary by reporting period.

6. **Schedules are cross-period.** A `FinancialSchedule` may contain columns for multiple periods. It lives at the section level, not inside a `PeriodSnapshot`.

7. **Synonyms are never lost.** The original key name as extracted by the VLM is preserved in `FieldObservation.synonym`. The mapping from `"Balance as at December 31, 2024 - Share Capital"` to canonical `"share_capital"` is always traceable.

---

## 12. Relationship to Source of Truth

The Source of Truth and System of Record are complementary:

| Aspect | Source of Truth | System of Record |
|---|---|---|
| **Organizing principle** | Document structure (pages, sections) | Domain structure (financial sections, periods) |
| **Key names** | As extracted by VLM | Canonical, normalized |
| **Values** | Single per extraction | Multi-valued with provenance |
| **Tables** | Raw rows and columns | Domain-typed schedules |
| **Period handling** | Embedded in key names (`_2024`) | First-class `ReportingPeriod` objects |
| **Immutability** | Immutable extraction record | Curated, may be re-voted |

The Source of Truth feeds the System of Record. The transformation pipeline is:

```
Source of Truth (raw extraction)
  → Section Discovery (LLM identifies financial sections)
  → Period Detection (LLM identifies reporting periods from key suffixes and context)
  → Field Normalization (canonical names, field types, synonym mapping)
  → Observation Assembly (multi-value aggregation across pages)
  → Preference Voting (select best observation per field)
  → Schedule Promotion (raw tables → domain-typed schedules)
  → System of Record (FinancialStatement aggregate)
```

---

## 13. Java Record Sketch

```java
// Core value objects
record FieldObservation(String value, int sourcePage, String sourceSection,
    String synonym, double confidence, boolean preferred, Instant extractedAt) {}

record DomainField(String canonicalName, String displayLabel, FieldType fieldType,
    List<FieldObservation> observations) {
    FieldObservation bestObservation() {
        return observations.stream().filter(FieldObservation::preferred).findFirst().orElse(observations.getFirst());
    }
}

enum FieldType { MONETARY, PERCENTAGE, TEXT, DATE, RATIO, IDENTIFIER }

// Identity
record EntityIdentity(DomainField companyName, DomainField jurisdiction,
    DomainField currency, DomainField documentType,
    List<DomainField> additionalIdentifiers) {}

// Periods
record ReportingPeriod(String year, DomainField periodLabel, DomainField periodDate) {}

// Sections
record FinancialSection(String name, SectionType sectionType, Integer noteNumber,
    List<Integer> sourcePages, List<DomainField> sectionFields,
    Map<String, PeriodSnapshot> periodData, List<FinancialSchedule> schedules,
    List<Narrative> narratives) {}

record PeriodSnapshot(ReportingPeriod period, List<DomainField> fields) {}

enum SectionType { PRIMARY_STATEMENT, NOTE, AUDITOR_REPORT, DISCLOSURE }

// Schedules
record FinancialSchedule(String title, ScheduleType scheduleType,
    List<LineItem> lineItems, List<Integer> sourcePages,
    List<FieldObservation> sourceObservations) {}

record LineItem(String label, Map<String, DomainField> values,
    boolean isTotal, int indent) {}

enum ScheduleType { MOVEMENT, AGING, RECONCILIATION, COMPARISON, BALANCE }

// Narratives and Audit
record Narrative(String heading, String text, int sourcePage, String sourceSection) {}

record AuditInfo(DomainField auditorName, DomainField opinion,
    List<Narrative> keyAuditMatters) {}

// Aggregate Root
record FinancialStatement(EntityIdentity identity, List<ReportingPeriod> reportingPeriods,
    List<FinancialSection> sections, AuditInfo auditInfo) {}
```

---

## 14. Open Design Questions

| # | Question | Current Lean |
|---|----------|--------------|
| 1 | **Section discovery** — LLM-discovered at runtime vs predefined schema? | LLM-discovered with configurable expected-sections template |
| 2 | **Preference voting** — Rule-based (page authority, confidence) vs LLM-arbitrated? | Rule-based with LLM fallback for ties (reuse existing `ConsolidationMethod` strategies) |
| 3 | **Period detection** — How to distinguish `_2024` suffix from opening vs closing? | LLM contextual analysis + key name heuristics |
| 4 | **Schedule promotion** — Automatic detection of schedule type from table structure? | Heuristic (movement tables have opening/closing rows, aging has bucket headers) + LLM confirmation |
| 5 | **Cross-section references** — Should a field in "Lease Liabilities" reference its appearance in "Changes in Equity"? | Via observation provenance (same canonical name, different sourceSection) |

---

## 15. File Inventory (Planned)

```
src/main/java/com/fiveive/sor/
├── model/
│   ├── FieldObservation.java
│   ├── DomainField.java
│   ├── FieldType.java
│   ├── EntityIdentity.java
│   ├── ReportingPeriod.java
│   ├── FinancialSection.java
│   ├── PeriodSnapshot.java
│   ├── SectionType.java
│   ├── FinancialSchedule.java
│   ├── LineItem.java
│   ├── ScheduleType.java
│   ├── Narrative.java
│   ├── AuditInfo.java
│   └── FinancialStatement.java
├── builder/
│   └── FinancialStatementBuilder.java     (assembles SoR from pipeline output)
├── voting/
│   └── PreferenceVoter.java               (selects best observation per field)
└── discovery/
    ├── SectionDiscovery.java              (identifies financial sections)
    └── PeriodDetector.java                (identifies reporting periods)
```

---

*Design document for Prompt 22-23. Iteration 3 — multi-valued fields, year as composition object, no primitive strings for extracted data.*
