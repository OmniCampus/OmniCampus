# Chosen direction: Salt Line

Salt Line is the selected direction from design round 2. The full interactive reference is the self-contained comp at
[`round-2/salt-line.html`](round-2/salt-line.html); desktop previews are in
[`round-2/previews/salt-line.png`](round-2/previews/salt-line.png) (light) and
[`round-2/previews/salt-line-dark.png`](round-2/previews/salt-line-dark.png) (dark).

## The idea

Aveiro's salt pans, read as a calm working surface: mineral white, logo green and deep navy, with every dock on campus
drawn as one filled or empty cell. The dock plan is the product's data, not an illustration.

## System

- Navy `#071A36`, green `#00CD83`, green-ink `#007A4D`, green-mid `#00A86A`, paper `#F7F8F5`, grey `#667085`.
- Hanken Grotesk (SIL OFL), self-hosted in the app; a documented system fallback is acceptable.
- Light and dark themes; the Light/Dark choice persists across screens (`oc-theme`).
- State is always in words as well as colour: available green, full navy/white on dark, empty grey, charging/reserved
  neutral, with the exact why-not text beside each bike.
- The map stays a real Leaflet/OSM map with its attribution; the comp's map art is a visual reference. The dock cells,
  terminal list and terminal dock plan carry the Salt Line signature.

## Implementation

The stories and task mapping are in the frontend role-areas plan at
`docs/superpowers/plans/2026-12-09-frontend-role-areas.md`: SCRUM-686 epic, SCRUM-687 design system and shell,
SCRUM-688 end-user flows, SCRUM-689 operator/technician, SCRUM-690 client manager.
