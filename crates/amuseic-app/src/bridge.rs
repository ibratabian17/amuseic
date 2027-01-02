#[cxx_qt::bridge]
pub mod qobject {
    unsafe extern "C++" {
        include!("cxx-qt-lib/qstring.h");
        type QString = cxx_qt_lib::QString;

        include!("macos_window.h");
        fn amuseic_configure_macos_windows();
        fn amuseic_configure_video_window(aspect_ratio: f64, chrome_visible: bool);
        fn amuseic_set_keep_awake(enabled: bool);
        fn amuseic_preferred_language() -> QString;
        fn amuseic_update_macos_menu_state(
            has_track: bool,
            is_playing: bool,
            is_shuffled: bool,
            repeat_mode: i32,
            autoplay_enabled: bool,
            is_muted: bool,
            lyrics_open: bool,
            queue_open: bool,
            miniplayer_open: bool,
            track_is_favorited: bool,
            has_album: bool,
            has_artist: bool,
            can_go_back: bool,
            can_go_forward: bool,
            is_authenticated: bool,
            user_display_name: &QString,
        );
    }

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(QString, app_title)]
        #[qproperty(bool, is_playing)]
        #[qproperty(bool, is_shuffled)]
        #[qproperty(i32, repeat_mode)]
        #[qproperty(f64, volume)]
        #[qproperty(bool, is_muted)]
        #[qproperty(bool, lyrics_open)]
        #[qproperty(bool, queue_open)]
        #[qproperty(i32, i18n_revision)]
        #[qproperty(QString, active_locale)]
        #[qproperty(i32, themes_revision)]
        #[qproperty(bool, theme_install_busy)]
        #[qproperty(QString, theme_install_status)]
        #[qproperty(QString, theme_install_error)]
        #[qproperty(QString, last_installed_theme_id)]
        #[qproperty(bool, theme_browser_busy)]
        #[qproperty(QString, theme_browser_results_json)]
        #[qproperty(QString, theme_browser_error)]
        #[qproperty(bool, concert_location_busy)]
        #[qproperty(QString, concert_location_results_json)]
        #[qproperty(bool, update_checking)]
        #[qproperty(bool, update_checked)]
        #[qproperty(bool, update_available)]
        #[qproperty(QString, update_channel)]
        #[qproperty(QString, update_latest_version)]
        #[qproperty(QString, update_published_at)]
        #[qproperty(QString, update_release_notes)]
        #[qproperty(QString, update_release_url)]
        #[qproperty(QString, update_download_url)]
        #[qproperty(QString, update_asset_name)]
        #[qproperty(QString, update_error)]
        #[qproperty(QString, current_app_version)]
        #[qproperty(QString, current_build_channel)]
        #[qproperty(bool, update_can_self_update)]
        #[qproperty(bool, update_installing)]
        #[qproperty(f64, update_install_progress)]
        #[qproperty(QString, update_install_stage)]
        type AppBridge = super::AppBridgeRust;

        #[qinvokable]
        fn set_app_language(self: Pin<&mut AppBridge>, locale_code: &QString);

        #[qinvokable]
        fn available_languages_json(self: &AppBridge) -> QString;

        #[qinvokable]
        fn translate(self: &AppBridge, key: &QString, vars_json: &QString) -> QString;

        #[qinvokable]
        fn plural(self: &AppBridge, base_key: &QString, count: i32, vars_json: &QString)
        -> QString;

        #[qinvokable]
        fn resolve_route(self: &AppBridge, path: &QString) -> QString;

        #[qinvokable]
        fn toggle_play(self: Pin<&mut AppBridge>);

        #[qinvokable]
        fn toggle_shuffle(self: Pin<&mut AppBridge>);

        #[qinvokable]
        fn cycle_repeat(self: Pin<&mut AppBridge>);

        #[qinvokable]
        fn toggle_mute(self: Pin<&mut AppBridge>);

        #[qinvokable]
        fn configure_window(self: &AppBridge);

        #[qinvokable]
        fn configure_video_window(self: &AppBridge, aspect_ratio: f64, chrome_visible: bool);

        #[qinvokable]
        fn set_keep_awake(self: &AppBridge, enabled: bool);

        #[qinvokable]
        fn window_chrome_mode(self: &AppBridge) -> QString;

        #[qinvokable]
        fn restart_app(self: &AppBridge);

        #[qinvokable]
        fn update_macos_menu_state(self: &AppBridge, state_json: &QString);

        #[qsignal]
        fn menu_action(self: Pin<&mut AppBridge>, action_id: QString);

        /// Emitted by the opt-in debug channel so an agent can navigate
        /// without pointer input. QML routes it through `Router.navigate`.
        #[qsignal]
        fn debug_navigate(self: Pin<&mut AppBridge>, path: QString);

        #[qinvokable]
        fn tag_suggestions(self: &AppBridge, field: &QString, typed: &QString) -> QString;

        #[qinvokable]
        fn apply_title_tool(self: &AppBridge, tool_json: &QString, songs_json: &QString)
        -> QString;

        #[qinvokable]
        fn clipboard_cover(self: &AppBridge) -> QString;

        #[qinvokable]
        fn publish_selection(self: Pin<&mut AppBridge>, ids_json: &QString);

        #[qinvokable]
        fn load_settings_json(self: &AppBridge) -> QString;

        #[qinvokable]
        fn save_settings_json(self: &AppBridge, json: &QString);

        #[qinvokable]
        fn load_search_history_json(self: &AppBridge) -> QString;

        #[qinvokable]
        fn save_search_history_json(self: &AppBridge, json: &QString);

        #[qinvokable]
        fn clear_cache(self: &AppBridge);

        #[qinvokable]
        fn cached_video_url(self: &AppBridge, url: &QString, px: i32) -> QString;

        #[qinvokable]
        fn library_sync_state(self: &AppBridge) -> QString;

        #[qinvokable]
        fn list_themes_json(self: &AppBridge) -> QString;

        #[qinvokable]
        fn load_theme_json(
            self: &AppBridge,
            theme_id: &QString,
            config_overrides_json: &QString,
        ) -> QString;

        #[qinvokable]
        fn reload_themes(self: Pin<&mut AppBridge>);

        #[qinvokable]
        fn open_themes_folder(self: &AppBridge);

        #[qinvokable]
        fn themes_dir_path(self: &AppBridge) -> QString;

        #[qinvokable]
        fn install_github_theme(self: Pin<&mut AppBridge>, repo_spec: &QString);

        #[qinvokable]
        fn search_github_themes(self: Pin<&mut AppBridge>, query: &QString, sort: &QString);

        #[qinvokable]
        fn delete_user_theme(self: Pin<&mut AppBridge>, theme_id: &QString) -> bool;

        #[qinvokable]
        fn read_theme_css(self: &AppBridge, theme_id: &QString) -> QString;

        #[qinvokable]
        fn save_theme_css(self: Pin<&mut AppBridge>, theme_id: &QString, css: &QString) -> bool;

        #[qinvokable]
        fn create_theme_from_css(
            self: Pin<&mut AppBridge>,
            name: &QString,
            css: &QString,
        ) -> QString;

        #[qinvokable]
        fn add_concert_to_calendar(
            self: &AppBridge,
            title: &QString,
            venue: &QString,
            address: &QString,
            start_iso: &QString,
            share_url: &QString,
        ) -> bool;

        #[qinvokable]
        fn search_concert_locations(self: Pin<&mut AppBridge>, query: &QString);

        #[qinvokable]
        fn load_concert_recent_locations_json(self: &AppBridge) -> QString;

        #[qinvokable]
        fn save_concert_recent_locations_json(self: &AppBridge, json: &QString);

        #[qinvokable]
        fn hash_restrictions_pin(self: &AppBridge, pin: &QString) -> QString;

        #[qinvokable]
        fn verify_restrictions_pin(self: &AppBridge, pin: &QString, stored_hash: &QString) -> bool;

        #[qinvokable]
        fn open_external_url(self: &AppBridge, url: &QString);

        #[qinvokable]
        fn check_for_updates(self: Pin<&mut AppBridge>, channel: &QString);

        #[qinvokable]
        fn install_available_update(self: Pin<&mut AppBridge>);
    }

    impl cxx_qt::Threading for AppBridge {}

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(QString, current_path)]
        #[qproperty(bool, can_go_back)]
        #[qproperty(bool, can_go_forward)]
        type RouterBridge = super::RouterBridgeRust;

        #[qinvokable]
        fn navigate(self: Pin<&mut RouterBridge>, path: &QString) -> QString;

        #[qinvokable]
        fn go_back(self: Pin<&mut RouterBridge>) -> QString;

        #[qinvokable]
        fn go_forward(self: Pin<&mut RouterBridge>) -> QString;
    }

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(bool, is_authenticated)]
        #[qproperty(i32, authorization_status)]
        #[qproperty(bool, auth_busy)]
        #[qproperty(bool, apple_store_needs_2fa)]
        #[qproperty(QString, auth_error)]
        #[qproperty(QString, storefront)]
        #[qproperty(QString, language)]
        #[qproperty(QString, user_display_name)]
        #[qproperty(QString, user_handle)]
        #[qproperty(QString, user_avatar_url)]
        #[qproperty(bool, has_subscription)]
        #[qproperty(QString, pins_json)]
        #[qproperty(QString, playlists_json)]
        #[qproperty(bool, max_pins_reached)]
        #[qproperty(i32, library_revision)]
        #[qproperty(bool, library_sync_active)]
        #[qproperty(QString, library_sync_stage)]
        #[qproperty(f64, library_sync_progress)]
        #[qproperty(i32, library_sync_completed_steps)]
        #[qproperty(i32, library_sync_total_steps)]
        #[qproperty(i64, library_sync_last_unix)]
        #[qproperty(QString, library_sync_error)]
        #[qproperty(QString, social_profile_editor_json)]
        #[qproperty(QString, social_badging_json)]
        #[qproperty(bool, social_busy)]
        #[qproperty(QString, social_status_message)]
        #[qproperty(i32, social_revision)]
        #[qproperty(QString, social_search_results_json)]
        #[qproperty(bool, social_search_busy)]
        #[qproperty(QString, playlist_search_results_json)]
        #[qproperty(bool, playlist_search_busy)]
        #[qproperty(bool, playlist_edit_busy)]
        #[qproperty(QString, playlist_edit_error)]
        #[qproperty(i32, playlist_edit_revision)]
        #[qproperty(bool, song_tags_busy)]
        #[qproperty(bool, song_tags_loading)]
        #[qproperty(QString, song_tags_json)]
        #[qproperty(QString, song_tags_cover)]
        #[qproperty(QString, song_tags_catalog_cover)]
        #[qproperty(QString, song_tags_cover_file)]
        #[qproperty(QString, song_tags_lyrics)]
        #[qproperty(QString, song_tags_error)]
        #[qproperty(i32, song_tags_revision)]
        #[qproperty(i32, song_tags_done)]
        #[qproperty(i32, song_tags_total)]
        #[qproperty(i32, song_upload_current)]
        #[qproperty(i32, song_upload_total)]
        #[qproperty(QString, song_upload_errors)]
        #[qproperty(bool, collab_busy)]
        #[qproperty(QString, collab_error)]
        #[qproperty(QString, collab_invite_link)]
        #[qproperty(i32, collab_invite_type)]
        #[qproperty(i32, collab_revision)]
        type AuthBridge = super::AuthBridgeRust;

        #[qinvokable]
        fn init_session(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn sign_in_apple_account(
            self: Pin<&mut AuthBridge>,
            email: &QString,
            password: &QString,
            otp: &QString,
        );

        #[qinvokable]
        fn submit_apple_account_2fa(self: Pin<&mut AuthBridge>, code: &QString);

        #[qinvokable]
        fn cancel_apple_account_2fa(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn launch_oauth_sign_in(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn import_user_token(self: Pin<&mut AuthBridge>, token: &QString, storefront: &QString);

        #[qinvokable]
        fn sign_out(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn set_locale(self: Pin<&mut AuthBridge>, storefront: &QString, language: &QString);

        #[qinvokable]
        fn refresh_pins(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn pin_item(self: Pin<&mut AuthBridge>, item_id: &QString);

        #[qinvokable]
        fn unpin_item(self: Pin<&mut AuthBridge>, item_id: &QString);

        #[qinvokable]
        fn move_pin(self: Pin<&mut AuthBridge>, item_id: &QString, after_id: &QString);

        #[qinvokable]
        fn update_pin_action(self: Pin<&mut AuthBridge>, item_id: &QString, action: &QString);

        #[qinvokable]
        fn add_to_library(self: Pin<&mut AuthBridge>, kind: &QString, id: &QString);

        /// `in_library` of a song or album by library or catalog id, with `catalog_id` and `is_explicit` when only a playlist holds it.
        #[qinvokable]
        fn library_state_json(self: &AuthBridge, id: &QString) -> QString;

        #[qinvokable]
        fn delete_from_library(self: Pin<&mut AuthBridge>, kind: &QString, id: &QString);

        #[qinvokable]
        fn export_library(self: Pin<&mut AuthBridge>, file_url: &QString);

        /// The Songs page can show the edits that `song_tags_revision` announced.
        #[qsignal]
        fn song_list_updated(self: Pin<&mut AuthBridge>);

        /// The user's own lyrics of the song with this DAAP ID were changed or removed.
        #[qsignal]
        fn song_lyrics_saved(self: Pin<&mut AuthBridge>, daap_id: i32);

        /// Carries a locale key saying how a library change or export went.
        #[qsignal]
        fn library_toast(self: Pin<&mut AuthBridge>, message_key: QString);

        #[qsignal]
        fn item_rating_loaded(self: Pin<&mut AuthBridge>, id: QString, rating: i32);

        #[qsignal]
        fn suggest_less_failed(self: Pin<&mut AuthBridge>, id: QString);

        #[qsignal]
        fn library_share_url_resolved(
            self: Pin<&mut AuthBridge>,
            action_id: QString,
            kind: QString,
            url: QString,
        );

        #[qinvokable]
        fn resolve_library_share_url(
            self: Pin<&mut AuthBridge>,
            action_id: &QString,
            kind: &QString,
            id: &QString,
            catalog_id: &QString,
        );

        #[qinvokable]
        fn toggle_favorite(
            self: Pin<&mut AuthBridge>,
            kind: &QString,
            id: &QString,
            favorited: bool,
        );

        #[qinvokable]
        fn set_suggest_less(
            self: Pin<&mut AuthBridge>,
            kind: &QString,
            id: &QString,
            suggest_less: bool,
        );

        #[qinvokable]
        fn load_item_rating(self: Pin<&mut AuthBridge>, kind: &QString, id: &QString);

        #[qinvokable]
        fn add_to_playlist(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            track_id: &QString,
            track_kind: &QString,
        );

        #[qinvokable]
        fn create_playlist_with_item(
            self: Pin<&mut AuthBridge>,
            name: &QString,
            description: &QString,
            track_id: &QString,
            track_kind: &QString,
        );

        #[qinvokable]
        fn remove_from_playlist(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            track_ids: &QString,
        );

        #[qinvokable]
        fn update_playlist(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            name: &QString,
            description: &QString,
            is_public: bool,
        );

        #[qinvokable]
        fn upload_playlist_artwork(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            playlist_name: &QString,
            image_path: &QString,
        );

        #[qinvokable]
        fn set_playlist_cover_recipe(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            playlist_name: &QString,
            recipe_id: i32,
            palette_json: &QString,
        );

        #[qinvokable]
        fn save_playlist_edits(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            title: &QString,
            description: &QString,
            is_public: bool,
            metadata_changed: bool,
            cover_mode: &QString,
            image_path: &QString,
            recipe_id: i32,
            palette_json: &QString,
        );

        #[qinvokable]
        fn load_song_tags(self: Pin<&mut AuthBridge>, ids_json: &QString);

        #[qinvokable]
        fn cancel_song_tags_load(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn save_song_tags(
            self: Pin<&mut AuthBridge>,
            edited_json: &QString,
            cover: &QString,
            lyrics: &QString,
        );

        #[qinvokable]
        fn load_song_lyrics(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn prepare_cover_file(self: Pin<&mut AuthBridge>, cover: &QString);

        #[qinvokable]
        fn upload_songs(self: Pin<&mut AuthBridge>, urls_json: &QString);

        #[qinvokable]
        fn clear_playlist_edit_error(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn start_playlist_collaboration(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            playlist_name: &QString,
            require_approval: bool,
        );

        #[qinvokable]
        fn end_playlist_collaboration(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            playlist_name: &QString,
        );

        #[qinvokable]
        fn join_playlist_collaboration(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            invite_url: &QString,
        );

        #[qinvokable]
        fn leave_playlist_collaboration(self: Pin<&mut AuthBridge>, playlist_id: &QString);

        #[qinvokable]
        fn remove_playlist_collaborator(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            social_profile_id: &QString,
        );

        #[qinvokable]
        fn approve_playlist_collaborator(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            social_profile_id: &QString,
            approve: bool,
        );

        #[qinvokable]
        fn change_playlist_invite_type(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            playlist_name: &QString,
            require_approval: bool,
        );

        #[qinvokable]
        fn reset_playlist_invite_link(self: Pin<&mut AuthBridge>, playlist_id: &QString);

        #[qinvokable]
        fn clear_collab_error(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn react_to_playlist_track(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            track_id: &QString,
            emoji: &QString,
        );

        #[qinvokable]
        fn prepare_cropped_artwork_path(self: &AuthBridge) -> QString;

        #[qinvokable]
        fn reorder_playlist_tracks(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            from_index: i32,
            to_index: i32,
        );

        #[qinvokable]
        fn replace_playlist_tracks(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            tracks_json: &QString,
        );

        #[qinvokable]
        fn delete_playlist(self: Pin<&mut AuthBridge>, playlist_id: &QString);

        #[qinvokable]
        fn search_playlist_add_tracks(self: Pin<&mut AuthBridge>, term: &QString);

        #[qinvokable]
        fn clear_playlist_search(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn move_playlist_to_folder(
            self: Pin<&mut AuthBridge>,
            playlist_id: &QString,
            folder_id: &QString,
        );

        #[qinvokable]
        fn create_playlist_folder(self: Pin<&mut AuthBridge>, name: &QString);

        #[qinvokable]
        fn update_notification_settings(
            self: Pin<&mut AuthBridge>,
            artists_and_shows: bool,
            friends: bool,
        );

        #[qinvokable]
        fn follow_social_profile(self: Pin<&mut AuthBridge>, profile_id: &QString, follow: bool);

        #[qinvokable]
        fn cancel_follow_request(self: Pin<&mut AuthBridge>, profile_id: &QString);

        #[qinvokable]
        fn accept_follow_request(self: Pin<&mut AuthBridge>, profile_id: &QString);

        #[qinvokable]
        fn accept_all_follow_requests(self: Pin<&mut AuthBridge>, profile_ids_json: &QString);

        #[qinvokable]
        fn reject_follow_request(self: Pin<&mut AuthBridge>, profile_id: &QString);

        #[qinvokable]
        fn remove_follower(self: Pin<&mut AuthBridge>, profile_id: &QString);

        #[qinvokable]
        fn block_social_profile(self: Pin<&mut AuthBridge>, profile_id: &QString, block: bool);

        #[qinvokable]
        fn remove_recommended_friend(self: Pin<&mut AuthBridge>, profile_id: &QString);

        #[qinvokable]
        fn refresh_social_badging(self: Pin<&mut AuthBridge>, force_refresh: bool);

        #[qinvokable]
        fn search_social_profiles(self: Pin<&mut AuthBridge>, term: &QString);

        #[qinvokable]
        fn clear_social_search(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn load_social_profile_editor(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn save_social_profile(
            self: Pin<&mut AuthBridge>,
            name: &QString,
            handle: &QString,
            is_private: bool,
            hide_listening_to: bool,
            shared_playlist_ids_json: &QString,
            avatar_mode: &QString,
            avatar_image_path: &QString,
        );

        #[qinvokable]
        fn clear_max_pins_warning(self: Pin<&mut AuthBridge>);

        #[qinvokable]
        fn sync_library_now(self: Pin<&mut AuthBridge>);
    }

    impl cxx_qt::Threading for AuthBridge {}

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(bool, loading)]
        #[qproperty(QString, error_message)]
        #[qproperty(QString, refresh_error)]
        #[qproperty(QString, route_kind)]
        #[qproperty(QString, title)]
        #[qproperty(QString, subtitle)]
        #[qproperty(QString, artist_id)]
        #[qproperty(QString, artists_json)]
        #[qproperty(QString, artwork_url)]
        #[qproperty(QString, hero_artwork_url)]
        #[qproperty(QString, logo_artwork_url)]
        #[qproperty(QString, video_url)]
        #[qproperty(QString, video_url_mobile)]
        #[qproperty(QString, bg_color)]
        #[qproperty(QString, key_color)]
        #[qproperty(bool, is_dark_ambient)]
        #[qproperty(QString, editorial_notes)]
        #[qproperty(QString, genre)]
        #[qproperty(QString, release_date)]
        #[qproperty(QString, audio_traits_json)]
        #[qproperty(QString, copyright)]
        #[qproperty(QString, resource_id)]
        #[qproperty(QString, resource_kind)]
        #[qproperty(QString, catalog_id)]
        #[qproperty(QString, share_url)]
        #[qproperty(QString, classical_url)]
        #[qproperty(QString, replay_summary_json)]
        #[qproperty(bool, in_library)]
        #[qproperty(bool, is_favorited)]
        #[qproperty(bool, can_edit)]
        #[qproperty(bool, is_public)]
        #[qproperty(bool, has_collaboration)]
        #[qproperty(bool, is_collaborative_host)]
        #[qproperty(QString, collaboration_invite_url)]
        #[qproperty(i32, collaboration_invite_type)]
        #[qproperty(QString, collaborators_json)]
        #[qproperty(QString, follow_state)]
        #[qproperty(bool, is_own_profile)]
        #[qproperty(bool, is_private_profile)]
        #[qproperty(bool, is_verified_profile)]
        #[qproperty(bool, hide_listening_to)]
        #[qproperty(i32, pending_followers_count)]
        #[qproperty(QString, concert_start_iso)]
        #[qproperty(QString, concert_timezone)]
        #[qproperty(QString, concert_venue_name)]
        #[qproperty(QString, concert_venue_address)]
        #[qproperty(QString, concert_ticket_url)]
        #[qproperty(QString, concert_ticket_provider)]
        #[qproperty(QString, concert_tickets_json)]
        #[qproperty(QString, concert_geo_hash)]
        #[qproperty(QString, concert_location_name)]
        #[qproperty(QString, concert_date_preset)]
        #[qproperty(QString, concert_genres_json)]
        #[qproperty(QString, shelves_json)]
        #[qproperty(QString, tracks_json)]
        #[qproperty(QString, suggestions_json)]
        #[qproperty(QString, selected_artist_json)]
        #[qproperty(bool, selected_artist_loading)]
        #[qproperty(bool, library_more_available)]
        #[qproperty(bool, loading_more)]
        type PageModel = super::PageModelRust;

        #[qinvokable]
        fn load_route(self: Pin<&mut PageModel>, path: &QString);

        #[qinvokable]
        fn park(self: Pin<&mut PageModel>);

        #[qinvokable]
        fn unpark(self: Pin<&mut PageModel>);

        #[qinvokable]
        fn load_suggestions(self: Pin<&mut PageModel>, term: &QString);

        #[qinvokable]
        fn clear_suggestions(self: Pin<&mut PageModel>);

        #[qinvokable]
        fn set_header_favorited(self: Pin<&mut PageModel>, favorited: bool);

        #[qinvokable]
        fn set_header_in_library(self: Pin<&mut PageModel>, in_lib: bool);

        #[qinvokable]
        fn set_header_follow_state(self: Pin<&mut PageModel>, state: &QString);

        #[qinvokable]
        fn set_track_item_favorited(self: Pin<&mut PageModel>, track_id: &QString, favorited: bool);

        #[qinvokable]
        fn apply_playlist_header_update(
            self: Pin<&mut PageModel>,
            title: &QString,
            description: &QString,
            is_public: bool,
        );

        #[qinvokable]
        fn apply_playlist_tracks_json(self: Pin<&mut PageModel>, tracks_json: &QString);

        /// Sorts the whole library, not only the loaded pages, and reloads the Songs page if
        /// it is shown. `key` is a sort key of `LibraryPage.qml`.
        #[qinvokable]
        fn sort_library_songs(self: Pin<&mut PageModel>, key: &QString, ascending: bool);

        #[qinvokable]
        fn load_more_library_songs(self: Pin<&mut PageModel>);

        /// Searches the whole library, not only the loaded pages, and answers with
        /// `library_songs_found`. Gives no answer when the library is not stored.
        #[qinvokable]
        fn find_library_songs(self: Pin<&mut PageModel>, query: &QString);

        #[qsignal]
        fn library_songs_found(self: Pin<&mut PageModel>, query: QString, songs: QString);

        /// Searches the library artists and answers with `library_artists_found`. Gives no
        /// answer when the library is not stored.
        #[qinvokable]
        fn find_library_artists(self: Pin<&mut PageModel>, query: &QString);

        /// `ids` is a JSON array of artist IDs, closest match first.
        #[qsignal]
        fn library_artists_found(self: Pin<&mut PageModel>, query: QString, ids: QString);

        #[qinvokable]
        fn refresh_playlist_suggestions(self: Pin<&mut PageModel>, playlist_id: &QString);

        #[qinvokable]
        fn load_library_artist_detail(self: Pin<&mut PageModel>, artist_id: &QString);

        #[qinvokable]
        fn resolve_track_route(
            self: Pin<&mut PageModel>,
            track_id: &QString,
            track_kind: &QString,
            target: &QString,
            fallback_term: &QString,
        );

        #[qinvokable]
        fn resolve_artist_route(self: Pin<&mut PageModel>, artist_name: &QString);

        /// Finds the Apple Music page of a library album or artist and emits `resolved_route`.
        #[qinvokable]
        fn resolve_catalog_route(
            self: Pin<&mut PageModel>,
            kind: &QString,
            id: &QString,
            name: &QString,
        );

        /// The library page of an album, else its Apple Music page. Empty when neither is known.
        #[qinvokable]
        fn album_route(self: &PageModel, id: &QString, catalog_id: &QString) -> QString;

        /// The library page of an artist, else the Apple Music page. Empty when neither is known.
        #[qinvokable]
        fn artist_route(self: &PageModel, id: &QString, catalog_id: &QString) -> QString;

        #[qsignal]
        fn resolved_route(self: Pin<&mut PageModel>, route: QString);

        /// The next Songs page as a JSON array. `tracks_json` already contains it, and does
        /// not announce the change, so the page only has to parse the new songs.
        #[qsignal]
        fn library_songs_appended(self: Pin<&mut PageModel>, songs: QString);
    }

    #[namespace = "rust::cxxqtlib1"]
    unsafe extern "C++" {
        include!("cxx-qt-lib/common.h");

        /// QML creates its own pages; only tests need one from Rust.
        #[cxx_name = "make_unique"]
        #[allow(dead_code)]
        fn new_page_model() -> UniquePtr<PageModel>;
    }

    impl cxx_qt::Threading for PageModel {}

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(bool, is_playing)]
        #[qproperty(bool, is_loading)]
        #[qproperty(bool, has_track)]
        #[qproperty(bool, is_preview)]
        #[qproperty(QString, audio_badge)]
        #[qproperty(QString, audio_detail)]
        #[qproperty(QString, audio_quality)]
        #[qproperty(bool, sing_available)]
        #[qproperty(bool, sing_enabled)]
        #[qproperty(bool, sing_downloading)]
        #[qproperty(f64, sing_download_progress)]
        #[qproperty(QString, sing_status)]
        #[qproperty(QString, sing_backend)]
        #[qproperty(QString, sing_model)]
        #[qproperty(f64, vocal_level)]
        #[qproperty(QString, track_id)]
        #[qproperty(QString, track_kind)]
        #[qproperty(QString, track_title)]
        #[qproperty(bool, track_is_explicit)]
        #[qproperty(QString, track_subtitle)]
        #[qproperty(QString, track_artist)]
        #[qproperty(QString, track_album)]
        #[qproperty(QString, track_artwork_url)]
        #[qproperty(QString, track_bg_color)]
        #[qproperty(QString, track_artwork_video_url)]
        #[qproperty(QString, track_artwork_video_url_mobile)]
        #[qproperty(QString, track_hero_artwork_url)]
        #[qproperty(QString, track_artist_id)]
        #[qproperty(QString, track_artists_json)]
        #[qproperty(QString, track_album_id)]
        #[qproperty(bool, track_is_favorited)]
        #[qproperty(i64, position_ms)]
        #[qproperty(i64, duration_ms)]
        #[qproperty(f64, progress)]
        #[qproperty(bool, is_shuffled)]
        #[qproperty(i32, repeat_mode)]
        #[qproperty(bool, autoplay_enabled)]
        #[qproperty(f64, volume)]
        #[qproperty(bool, is_muted)]
        #[qproperty(bool, lyrics_open)]
        #[qproperty(bool, queue_open)]
        #[qproperty(i32, current_index)]
        #[qproperty(QString, queue_context_title)]
        #[qproperty(QString, upcoming_json)]
        #[qproperty(bool, upcoming_has_more)]
        #[qproperty(QString, history_json)]
        #[qproperty(QString, playback_error)]
        #[qproperty(bool, drm_cdm_loaded)]
        #[qproperty(QString, drm_device_info)]
        #[qproperty(bool, is_video)]
        #[qproperty(QString, video_url)]
        #[qproperty(QString, video_subtitles_json)]
        #[qproperty(QString, video_audio_tracks_json)]
        #[qproperty(QString, discord_rpc_status)]
        #[qproperty(QString, lastfm_status)]
        #[qproperty(QString, listenbrainz_status)]
        #[qproperty(QString, wrapper_status)]
        #[qproperty(bool, apple_store_signed_in)]
        #[qproperty(QString, apple_store_status)]
        #[qproperty(bool, apple_store_needs_2fa)]
        #[qproperty(QString, apple_store_device_info)]
        #[qproperty(bool, apple_store_has_device)]
        #[qproperty(bool, apple_store_device_limit)]
        #[qproperty(QString, lastfm_pending_token)]
        #[qproperty(QString, lastfm_auth_url)]
        #[qproperty(QString, lastfm_session_key)]
        #[qproperty(QString, lastfm_username)]
        #[qproperty(QString, listenbrainz_username)]
        #[qproperty(QString, offline_stats_json)]
        #[qproperty(QString, offline_status_message)]
        #[qproperty(i32, offline_revision)]
        #[qproperty(bool, cast_connected)]
        #[qproperty(bool, cast_connecting)]
        #[qproperty(bool, cast_scanning)]
        #[qproperty(QString, cast_device_id)]
        #[qproperty(QString, cast_device_name)]
        #[qproperty(QString, cast_device_protocol)]
        #[qproperty(QString, cast_status_text)]
        #[qproperty(QString, cast_devices_json)]
        #[qproperty(QString, cast_stream_url)]
        #[qproperty(QString, cast_error)]
        #[qproperty(bool, cast_tv_visuals_active)]
        #[qproperty(bool, cast_ffmpeg_available)]
        #[qproperty(bool, cast_local_screen_enabled)]
        #[qproperty(QString, ios_handoff_address)]
        #[qproperty(QString, ios_handoff_error)]
        #[qproperty(bool, ios_handoff_adding)]
        type PlayerBridge = super::PlayerBridgeRust;

        #[qinvokable]
        fn init_player(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn save_playback_state(self: &PlayerBridge);

        #[qinvokable]
        fn play_tracks_json(
            self: Pin<&mut PlayerBridge>,
            tracks_json: &QString,
            start_index: i32,
            shuffled: bool,
            container_id: &QString,
            context_title: &QString,
        );

        #[qinvokable]
        fn play_payload_json(self: Pin<&mut PlayerBridge>, payload_json: &QString, shuffled: bool);

        #[qinvokable]
        fn play_library_songs_shuffled(self: Pin<&mut PlayerBridge>, context_title: &QString);

        #[qinvokable]
        fn play_next_json(self: Pin<&mut PlayerBridge>, payload_json: &QString);

        #[qinvokable]
        fn play_later_json(self: Pin<&mut PlayerBridge>, payload_json: &QString);

        #[qinvokable]
        fn insert_queue_tracks_json(
            self: Pin<&mut PlayerBridge>,
            payload_json: &QString,
            slot: i32,
        );

        #[qinvokable]
        fn toggle_play(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn pause_playback(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn next_track(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn previous_track(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn seek_ms(self: Pin<&mut PlayerBridge>, pos_ms: i64);

        #[qinvokable]
        fn seek_fraction(self: Pin<&mut PlayerBridge>, fraction: f64);

        #[qinvokable]
        fn set_volume_level(self: Pin<&mut PlayerBridge>, volume: f64);

        #[qinvokable]
        fn toggle_mute(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn toggle_shuffle(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn cycle_repeat(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn toggle_autoplay(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn play_queue_index(self: Pin<&mut PlayerBridge>, index: i32);

        #[qinvokable]
        fn show_upcoming(self: Pin<&mut PlayerBridge>, count: i32);

        #[qinvokable]
        fn remove_queue_item(self: Pin<&mut PlayerBridge>, index: i32);

        #[qinvokable]
        fn remove_queue_items(self: Pin<&mut PlayerBridge>, indices: &QString);

        #[qinvokable]
        fn move_queue_items(self: Pin<&mut PlayerBridge>, indices: &QString, slot: i32);

        #[qinvokable]
        fn clear_queue(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn clear_history(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn load_preview_mock(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn import_wvd_path(self: Pin<&mut PlayerBridge>, path: &QString);

        #[qinvokable]
        fn clear_wvd(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn set_track_favorited(self: Pin<&mut PlayerBridge>, favorited: bool);

        #[qinvokable]
        fn close_video(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn create_station(self: Pin<&mut PlayerBridge>, seed_id: &QString, seed_kind: &QString);

        #[qinvokable]
        fn report_video_ended(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn sync_video_progress(self: Pin<&mut PlayerBridge>, position_ms: i64, duration_ms: i64);

        #[qinvokable]
        fn sync_video_playing(self: Pin<&mut PlayerBridge>, playing: bool);

        #[qsignal]
        fn video_seek_requested(self: Pin<&mut PlayerBridge>, position_ms: i64);

        #[qinvokable]
        fn select_audio_quality(self: Pin<&mut PlayerBridge>, quality: &QString);

        #[qinvokable]
        fn select_download_quality(self: Pin<&mut PlayerBridge>, quality: &QString);

        #[qinvokable]
        fn set_download_dolby_atmos(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn toggle_sing_mode(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn enable_sing_on_the_fly(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn disable_sing_on_the_fly(self: Pin<&mut PlayerBridge>, delete_cache: bool);

        #[qinvokable]
        fn select_sing_backend(self: Pin<&mut PlayerBridge>, backend: &QString);
        #[qinvokable]
        fn select_sing_model(self: Pin<&mut PlayerBridge>, model: &QString);

        #[qinvokable]
        fn adjust_vocal_level(self: Pin<&mut PlayerBridge>, level: f64);

        #[qinvokable]
        fn set_playback_transitions(
            self: Pin<&mut PlayerBridge>,
            gapless: bool,
            crossfade_mode: &QString,
            crossfade_seconds: i32,
        );

        #[qinvokable]
        fn set_museic_eq(self: Pin<&mut PlayerBridge>, config_json: &QString);

        #[qinvokable]
        fn set_listening_history(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn set_allow_explicit_content(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn set_restrict_music_videos(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn set_sound_check(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn set_capture_media_keys(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn set_track_notifications(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn update_integrations_config(self: Pin<&mut PlayerBridge>, config_json: &QString);

        #[qinvokable]
        fn sign_in_apple_store(self: Pin<&mut PlayerBridge>, email: &QString, password: &QString);

        #[qinvokable]
        fn submit_apple_store_2fa(self: Pin<&mut PlayerBridge>, code: &QString);

        #[qinvokable]
        fn sign_out_apple_store(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn refresh_apple_store_status(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn deauthorize_apple_store_device(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn open_apple_manage_devices(self: &PlayerBridge);

        #[qinvokable]
        fn start_lastfm_auth(self: Pin<&mut PlayerBridge>, api_key: &QString, api_secret: &QString);

        #[qinvokable]
        fn complete_lastfm_auth(
            self: Pin<&mut PlayerBridge>,
            api_key: &QString,
            api_secret: &QString,
            token: &QString,
        );

        #[qinvokable]
        fn disconnect_lastfm(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn validate_listenbrainz_token(self: Pin<&mut PlayerBridge>, token: &QString);

        #[qinvokable]
        fn disconnect_listenbrainz(self: Pin<&mut PlayerBridge>);
        #[qinvokable]
        fn set_dolby_passthrough(self: &PlayerBridge, enabled: bool);

        #[qinvokable]
        fn refresh_offline_stats(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn set_song_cache_settings(self: Pin<&mut PlayerBridge>, enabled: bool, max_mb: i32);

        #[qinvokable]
        fn clear_song_cache(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn download_track_json(self: Pin<&mut PlayerBridge>, track_json: &QString);

        #[qinvokable]
        fn remove_offline_download(self: Pin<&mut PlayerBridge>, track_id: &QString);

        #[qinvokable]
        fn clear_all_offline_downloads(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn verify_offline_lease(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn download_tracks_json(self: Pin<&mut PlayerBridge>, tracks_json: &QString);

        #[qinvokable]
        fn download_container_json(self: Pin<&mut PlayerBridge>, payload_json: &QString);

        #[qinvokable]
        fn remove_album_offline_downloads(self: Pin<&mut PlayerBridge>, album_key: &QString);

        #[qinvokable]
        fn remove_tracks_offline_json(self: Pin<&mut PlayerBridge>, track_ids_json: &QString);

        #[qinvokable]
        fn set_ios_handoff_enabled(self: Pin<&mut PlayerBridge>, enabled: bool);

        #[qinvokable]
        fn add_ios_handoff_shortcut(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn scan_cast_devices(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn connect_cast_device(self: Pin<&mut PlayerBridge>, device_id: &QString);

        #[qinvokable]
        fn connect_cast_manual(
            self: Pin<&mut PlayerBridge>,
            protocol: &QString,
            host: &QString,
            port: i32,
            name: &QString,
        );

        #[qinvokable]
        fn disconnect_cast(self: Pin<&mut PlayerBridge>);

        #[qinvokable]
        fn set_cast_tv_visuals(self: Pin<&mut PlayerBridge>, enabled: bool);

        #[qinvokable]
        fn set_cast_tv_video_config(
            self: Pin<&mut PlayerBridge>,
            width: i32,
            height: i32,
            fps: i32,
            bitrate_kbps: i32,
        );
    }

    impl cxx_qt::Threading for PlayerBridge {}

    extern "RustQt" {
        #[qobject]
        #[qml_element]
        #[qproperty(bool, loading)]
        #[qproperty(bool, has_lyrics)]
        #[qproperty(bool, is_synced)]
        #[qproperty(bool, is_word_synced)]
        #[qproperty(QString, song_id)]
        #[qproperty(QString, language)]
        #[qproperty(QString, timing_mode)]
        #[qproperty(bool, has_translations)]
        #[qproperty(bool, has_transliterations)]
        #[qproperty(bool, show_translation)]
        #[qproperty(bool, show_transliteration)]
        #[qproperty(bool, translation_loading)]
        #[qproperty(bool, transliteration_loading)]
        #[qproperty(bool, offline_romanization_enabled)]
        #[qproperty(QString, lines_json)]
        #[qproperty(QString, agents_json)]
        #[qproperty(QString, songwriters_json)]
        #[qproperty(QString, lyrics_source)]
        #[qproperty(QString, lyrics_source_url)]
        #[qproperty(QString, lyrics_curator)]
        #[qproperty(QString, lyrics_curator_url)]
        #[qproperty(QString, active_provider)]
        #[qproperty(bool, external_lyrics_enabled)]
        #[qproperty(bool, prefer_external_lyrics)]
        #[qproperty(QString, preferred_provider)]
        #[qproperty(QString, custom_kpoe_url)]
        #[qproperty(QString, error_message)]
        #[qproperty(i32, active_line_index)]
        #[qproperty(i32, active_word_index)]
        #[qproperty(f64, active_word_progress)]
        #[qproperty(i32, active_bg_word_index)]
        #[qproperty(bool, snippet_loading)]
        #[qproperty(QString, snippet_json)]
        #[qproperty(QString, snippet_error)]
        type LyricsBridge = super::LyricsBridgeRust;

        #[qinvokable]
        fn load_for_track(self: Pin<&mut LyricsBridge>, song_id: &QString);

        #[qinvokable]
        fn update_playback_position(self: Pin<&mut LyricsBridge>, pos_ms: i64);

        #[qinvokable]
        fn set_translation_enabled(self: Pin<&mut LyricsBridge>, enabled: bool);

        #[qinvokable]
        fn set_transliteration_enabled(self: Pin<&mut LyricsBridge>, enabled: bool);

        #[qinvokable]
        fn set_offline_romanizer_enabled(self: Pin<&mut LyricsBridge>, enabled: bool);

        #[qinvokable]
        fn reload_with_provider(self: Pin<&mut LyricsBridge>, provider: &QString);

        /// Loads the lyrics again when they are those of this song.
        #[qinvokable]
        fn reload_saved_lyrics(self: Pin<&mut LyricsBridge>, daap_id: i32);

        #[qinvokable]
        fn update_lyrics_config(self: Pin<&mut LyricsBridge>, config_json: &QString);

        #[qinvokable]
        fn clear_lyrics_cache(self: Pin<&mut LyricsBridge>);

        #[qinvokable]
        fn request_translation(self: Pin<&mut LyricsBridge>, force_reload: bool);

        #[qinvokable]
        fn request_transliteration(self: Pin<&mut LyricsBridge>, force_reload: bool);

        #[qinvokable]
        fn set_drawer_open(self: Pin<&mut LyricsBridge>, open: bool);

        #[qinvokable]
        fn fetch_snippet(
            self: Pin<&mut LyricsBridge>,
            song_id: &QString,
            ts_ms: i64,
            te_ms: i64,
            tk: &QString,
            fallback_lines_json: &QString,
            title: &QString,
            artist: &QString,
            album: &QString,
            artwork_url: &QString,
        );

        #[qinvokable]
        fn load_mock_ttml_sample(self: Pin<&mut LyricsBridge>);
    }

    impl cxx_qt::Threading for LyricsBridge {}
}

mod app;
mod auth;
pub(crate) mod debug_server;
mod ios_handoff;
mod ios_handoff_receive;
pub(crate) mod library_cli;
mod library_export;
pub(crate) mod library_sync;
mod lyrics;
mod page;
mod player;
mod router;
mod song_tags;
pub(crate) use song_tags::saved_lyrics;
mod song_upload;
pub(crate) mod state;
pub(crate) mod tags_cli;

pub use app::AppBridgeRust;
pub use auth::AuthBridgeRust;
pub use lyrics::LyricsBridgeRust;
pub use page::PageModelRust;
pub use player::{PlayerBridgeRust, init_sing_model};
pub use router::RouterBridgeRust;
pub use state::{set_local_cast_flag, settings_dir_path};
