# Documentation — `SKILL.md`

> Office Docs, Spreadsheets, Presentations & Editable Diagrams for **Zero**.
> Root: `/opt/zero-skills/documentation/repos/` (never re-clone existing folders)

## 1-Line Repo Map (Pick Right Tool From User Prompt)
- **`CLI-Anything · LibreOffice`** (`repos/CLI-Anything/libreoffice/agent-harness`) — Writer docs/reports/PDFs (`.docx`/`.odt`/`.pdf`), Calc sheets/trackers/formulas (`.xlsx`), and Impress slide decks (`.pptx`).
- **`CLI-Anything · Draw.io`** (`repos/CLI-Anything/drawio/agent-harness`) — Editable system architecture, cloud/network maps, UML, wireframes & org charts (`.drawio`/`.svg`/`.png`).
- **`CLI-Anything · Mermaid`** (`repos/CLI-Anything/mermaid/agent-harness`) — Fast code-friendly flowcharts, sequence diagrams, ERDs, state machines & Gantt charts (`.mmd`/`.svg`/`.png`).

## Auto-Routing Table
| Prompt asks for… | Use | Output |
| :--- | :--- | :--- |
| Report, proposal, SOP, invoice, resume, formatted PDF | **LibreOffice Writer** | `.docx` + `.pdf` preview |
| Budget, data table, tracker, formulas, summary workbook | **LibreOffice Calc** | `.xlsx` + `.pdf` |
| Pitch deck, class presentation, visual slide deck | **LibreOffice Impress** | `.pptx` + `.pdf` |
| Editable architecture, UML, network, org chart, wireframe | **Draw.io** | `.drawio` + `.png`/`.svg` |
| Quick flowchart, ERD, sequence, Gantt chart | **Mermaid** | `.mmd` + `.png`/`.svg` |
| Proposal/spec **with** diagrams | **Draw.io / Mermaid → LibreOffice** | `.docx`/`.pdf` with embedded visuals |

## Fast Execution Rules
1. **Check first:** `ls /opt/zero-skills/documentation/repos/CLI-Anything/` — never re-clone `CLI-Anything`.
2. **Mobile-friendly previews:** Always export a `.pdf` copy via `soffice --headless --convert-to pdf` for docs/sheets/slides, and `.png` for diagrams, so the user can view them directly inside Zero.
3. **Clean formatting & math:** No `#REF!`/`#DIV/0!` errors, no overlapping Draw.io arrows, concise labels, clean headings & balanced spacing.
4. **Report exact saved paths** for both editable source and rendered preview.
