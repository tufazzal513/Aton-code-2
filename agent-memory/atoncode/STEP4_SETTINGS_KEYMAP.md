# STEP 4 — Settings key map (Phase A, 2026-12-11)

> MASTER_PROMPT STEP 4 "Save: settings key list" — এই ফাইলটাই সেই তালিকা।
> Storage: **একটাই DataStore** `aton_preferences` (`preferencesDataStore`)।
> Repository: `data/preferences/UserPreferencesRepository.kt` (1 file, 62 keys, ~500 lines)।
> Keys = `private object Keys`-এ `stringPreferencesKey` / `booleanPreferencesKey` /
> `intPreferencesKey` / `floatPreferencesKey`। সব key-এর snake_case নাম **অপরিবর্তিত রাখতে হবে**।
> Defaults = `data class UserPreferences` (line 68–132)। Migration layer **নেই** —
> নতুন key যোগ হলে `prefs[Keys.X] ?: <default>` প্যাটার্নে পড়া হয়, তাই পুরনো ডেটা নিরাপদ।

## ১. Key → বর্তমান UI location

| Group | Keys | এখন কোথায় |
|---|---|---|
| Theme/appearance | `theme_mode`, `active_theme_id`, `custom_themes_json`, `app_language` | `SettingsAppScreen` → `AppearanceSectionCard` |
| AI response | `ai_response_language`, `reasoning_effort`, `max_output_tokens`, `temperature`, `context_compaction_limit`, `context_strategy`, `default_agent_mode` | `SettingsScreen` AI group → `ReasoningEffortCard` |
| Provider/model | `default_provider_id`, `default_model_id`, `auto_key_fallback`, `fallback_order_json`, `last_model_per_provider_json`, `tool_calling_mode_by_model_json` | AI group → Providers / Auto-switch |
| Web search | `web_search_enabled`, `web_search_provider`, `web_search_api_url`, `web_search_api_key_preview`, `web_search_max_results` | ⚠️ **unreachable** (`ActiveSettingsDialog.WEB_SEARCH` কেউ খোলে না) |
| Permissions | `permission_mode`, `auto_approve_commands`, `command_timeout_seconds` | Agent group → Auto-approve / Commands execution |
| Terminal | `terminal_default_working_dir`, `terminal_timeout_seconds`, `terminal_output_line_limit`, `terminal_history_enabled`, `terminal_approval_mode`, `terminal_auto_scroll`, `terminal_font_size_sp` | `SettingsTerminalScreen` → `TerminalBehaviourSectionCard` |
| Linux env | (DataStore-এ নয় — `LinuxEnvironmentManager` state + prefix files) | `SettingsTerminalScreen` → Linux / NativePrefix |
| Editor IDE | `editor_font_size_sp`, `editor_tab_size`, `editor_insert_spaces`, `editor_word_wrap`, `editor_show_line_numbers`, `editor_autosave_mode`, `editor_auto_close_brackets`, `editor_show_whitespace`, `editor_fold_arrows`, `editor_color_scheme` | `SettingsWorkspaceScreen` → `EditorAndFilesSectionCard` |
| Project tree | `project_tree_show_hidden`, `project_tree_show_details`, `project_tree_pane_width_dp`, `project_tree_expanded_json`, `project_editor_tabs_json` | `SettingsWorkspaceScreen` (tree toggles) + IDE runtime |
| IDE panel | `ide_bottom_panel_tab`, `ide_bottom_panel_height_dp` | IDE runtime (settings UI নেই) |
| Storage | `custom_saf_workspace_uri`, `storage_onboarding_dismissed`, `legacy_migration_dismissed` | `SettingsWorkspaceScreen` → Storage card / `StorageRoute` |
| GitHub | `github_selected_account_id`, `github_selected_owner`, `github_selected_repo`, `github_selected_branch`, `github_permission_mode`, `github_client_id` | `SettingsWorkspaceScreen` → `GitHubSettingsSectionCard` |
| Background | `background_work_enabled`, `background_notifications`, `voice_completion_enabled`, `background_onboarding_dismissed` | ⚠️ `voice_completion_enabled` reachable; **`background_work_enabled` / `background_notifications` setter আছে, UI caller নেই** |

## ২. প্রস্তাবিত section → key/entry mapping (Phase B)

| Section | Entry id | ফাইলে যায় |
|---|---|---|
| **General** | `general.appearance` | `SettingsAppRoute` |
| | `general.language` | `SettingsAppRoute` (Appearance card-এর ভেতরে) |
| | `general.ai_language` | AI sub-page |
| | `general.background` | General sub-page → Background work & voice |
| **AI** | `ai.providers` | AI sub-page (Providers card) |
| | `ai.reasoning` | AI sub-page (`ReasoningEffortCard`) |
| | `ai.autoswitch` | AI sub-page |
| | `ai.skills` | AI sub-page |
| | `ai.mcp` | AI sub-page |
| | `ai.websearch` | AI sub-page → `WebSearchConfigDialog` (নতুন করে সংযোগ) |
| **Develop** | `dev.terminal` | `SettingsTerminalRoute` |
| | `dev.linux` | `SettingsTerminalRoute` (Linux/native prefix card) |
| | `dev.editor` | `SettingsWorkspaceRoute` (Editor & files) |
| | `dev.permissions` | Develop sub-page (auto-approve + rules) |
| | `dev.commands` | Develop sub-page (custom commands + execution) |
| | `dev.github` | `GitHubRoute` |
| **Data** | `data.storage` | `StorageRoute` |
| | `data.backup` | Data sub-page (export/import/paste providers) |
| | `data.history` | Data sub-page → Clear session history dialog |
| **System** | `system.diagnostics` | System sub-page (Linux diagnostics / native pty probe) |
| | `system.privacy` | System sub-page → Privacy dialog |
| | `system.licenses` | System sub-page → Licenses dialog |
| | `system.about` | System sub-page → About card |

## ৩. Phase A-তে পাওয়া অসঙ্গতি (Step 4-এ ঠিক করার লক্ষ্য)

1. `SettingsScreen`-এর ৩টি প্যারামিটার **কখনো ব্যবহার হয় না**: `onOpenProviders`,
   `onOpenProviderDetail`, `onOpenAddProvider` ⇒ `composable<ProvidersRoute>` (AtonNavHost:697)
   আসলে **পৌঁছানো যায় না**।
2. `ActiveSettingsDialog`-এর ৮টির মধ্যে **৭টি unreachable** (AGENT, WEB_SEARCH, PERMISSIONS,
   BACKGROUND_TASKS, CLEAR_HISTORY, PRIVACY, LICENSES)। শুধু MCP পৌঁছায় (MCP card-এর
   "Inspect all" ⇒ SettingsScreen:1154)।
3. `AdvancedToolsSectionCard` (SettingsExtrasComponents:1804, ~125 lines) **কোথাও কল হয় না** — dead code।
   উপরের ৭টি ডায়ালগ ওটার মাধ্যমেই খোলার কথা ছিল।
4. `setBackgroundWorkEnabled` / `setBackgroundNotificationsEnabled` — VM-এ আছে, UI caller নেই।
5. Migration/VERSION layer নেই; `dataStore.data.map { }`-এ `.catch` নেই ⇒ corrupted prefs-এ crash সম্ভব।
6. Search আজ **hardcoded keyword list** (`matches(vararg terms)`, SettingsScreen:272) — registry নয়।

## ৪. বর্তমান ফাইল-আকার (split লক্ষ্য)

| File | Lines | ভূমিকা |
|---|---|---|
| `SettingsScreen.kt` | 1733 | home (AI/Agent/Workspace/App groups) + 11 dialog host blocks |
| `SettingsExtrasComponents.kt` | 2621 | ২০টি section card (AI/Agent/Workspace/App-এর সব কার্ড) |
| `SettingsViewModel.kt` | 1252 | 62 key-এর read + ৩৮টি `set*` |
| `Phase7Dialogs.kt` | 1048 | MCP/WebSearch/Background/Permissions ডায়ালগ |
| `SettingsDialogs.kt` | 284 | Agent/MCP/others ডায়ালগ |
| `ThemeGalleryScreen.kt` | 315 | theme gallery |
| `LinuxEnvironmentSection.kt` | 292 | Linux card |
| `TerminalBehaviourSection.kt` | 231 | terminal behaviour card |
| `ThemeEditorDialog.kt` | 165 | theme editor |
| `NativePrefixSection.kt` | 146 | native prefix card |
| `SettingsWorkspaceScreen.kt` | 145 | Workspace sub-page |
| `SettingsTerminalScreen.kt` | 129 | Terminal sub-page |
| `SettingsAppScreen.kt` | 89 | App sub-page |
