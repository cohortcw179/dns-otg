# Dashboard preview: Phase 2

The Home screen has Overview and Advanced modes. All account analytics use the existing Control D analytics service with the selected profile, endpoint and period. Custom date ranges are supported, subject to server-side retention.

Advanced panels:
- Activity: seven complete UTC days before the selected end date, hourly action buckets where verifiable, and equal-length period comparisons. Unreported buckets are unknown, not zero.
- Rules & filters: observed top custom-rule, filter and service trigger matches and totals by action. These are not an unused-rule audit.
- Traffic: protocol counts, interactive category groups and category drill-down, and source-country rankings. Category counts may overlap.
- Latency: user-started foreground-only RTT samples for the current phone, not remote endpoint latency. Up to 60 in-memory samples; no disk database or background worker.

## Manual checks
1. Install the debug APK alongside the stable app. Authenticate with your own token.
2. Change dates, profile and endpoint in Home and switch between Overview and Advanced.
3. Check a heatmap cell against Statistics for the same UTC hour; grey cells must not look like zero activity.
4. Compare rules and categories against the existing Analytics screen. Verify custom rule totals by action.
5. Start/stop latency monitoring, background the app and return; verify that measurements pause when not resumed. Leave the latency panel and confirm samples reset.
6. Check both themes, narrow screen, rotation and existing widgets/navigation.

Phase 3 local persistence and Phase 4 Android integrations are intentionally on hold.
