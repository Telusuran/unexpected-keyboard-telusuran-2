# Blueprint: GIF Sticker & Animation Feature for Unexpected Keyboard

## Overview

This document outlines the architecture and implementation plan for adding GIF sticker creation, animation support, and integration with external services (Tenor/Giphy) to Unexpected Keyboard while maintaining performance through lazy loading and on-demand initialization.

---

## 1. Design Principles

### 1.1 Core Philosophy
- **Optional & Opt-in**: Features must be disabled by default, respecting the app's privacy-focused nature
- **Lazy Loading**: Heavy components only initialize when explicitly activated by user
- **Non-Intrusive**: Main typing experience remains unaffected when media features are inactive
- **Privacy-First**: Clear disclosure of network usage, optional API keys, local-only mode available

### 1.2 Performance Goals
- Zero impact on keyboard launch time when feature is disabled
- <100ms activation time when enabled
- No UI freezing during GIF encoding/search operations
- Memory footprint <10MB when idle, <50MB when active

---

## 2. Architecture

### 2.1 Module Structure

```
srcs/juloo.keyboard2/
├── media/                          # NEW: Media feature module
│   ├── MediaModeManager.java       # Central coordinator for media features
│   ├── MediaPaneView.java          # Base class for media panes
│   ├── gif/                        # GIF creation sub-module
│   │   ├── GifEncoder.java         # GIF encoding engine
│   │   ├── VideoToGifConverter.java# Video to GIF frame extractor
│   │   ├── GifConfig.java          # GIF encoding settings
│   │   └── GifPreviewView.java     # Preview & send interface
│   ├── sticker/                    # Sticker management sub-module
│   │   ├── StickerPack.java        # Sticker pack data model
│   │   ├── StickerStore.java       # Local sticker storage
│   │   ├── StickerGridView.java    # Sticker grid UI component
│   │   └── StickerPagerAdapter.java# Pack navigation
│   └── network/                    # Network sub-module (lazy-loaded)
│       ├── GiphyClient.java        # Giphy API integration
│       ├── TenorClient.java        # Tenor API integration
│       ├── ApiKeyManager.java      # API key storage & validation
│       └── ImageDownloader.java    # Image caching & download
├── KeyValue.java                   # MODIFIED: Add MEDIA event
└── Keyboard2.java                  # MODIFIED: Add media pane handling
```

### 2.2 Component Dependencies

```
┌─────────────────────────────────────────────────────────┐
│                  Keyboard2 (InputMethodService)         │
│  - Manages input view switching                         │
│  - Handles SWITCH_MEDIA events                          │
└────────────────────┬────────────────────────────────────┘
                     │
                     ▼
┌─────────────────────────────────────────────────────────┐
│               MediaModeManager (Singleton)              │
│  - Lazy initialization of media components              │
│  - State management (enabled/disabled/active)           │
│  - Coordinates between GIF, Sticker, Network modules    │
└────┬──────────────────────┬──────────────────┬─────────┘
     │                      │                  │
     ▼                      ▼                  ▼
┌─────────────┐    ┌─────────────────┐   ┌──────────────┐
│ GIF Creator │    │ Sticker Manager │   │ Network Client│
│ - Encoder   │    │ - Local packs   │   │ - Giphy      │
│ - Video2Gif │    │ - User imports  │   │ - Tenor      │
│ - Preview   │    │ - Grid display  │   │ - Caching    │
└─────────────┘    └─────────────────┘   └──────────────┘
```

---

## 3. Implementation Phases

### Phase 1: Foundation & Infrastructure

#### 3.1.1 Add Media Event to KeyValue.java
**File**: `srcs/juloo.keyboard2/KeyValue.java`

Add new events to the `Event` enum:
```java
SWITCH_MEDIA,           // Open media pane
SWITCH_BACK_MEDIA,      // Return to keyboard from media pane
MEDIA_GIF_CREATE,       // Start GIF creation mode
MEDIA_STICKER_BROWSE,   // Browse stickers
MEDIA_SEARCH_GIPHY,     // Search Giphy (if enabled)
MEDIA_SEARCH_TENOR,     // Search Tenor (if enabled)
```

#### 3.1.2 Update Keyboard2.java
**File**: `srcs/juloo.keyboard2/Keyboard2.java`

Add media pane management:
```java
private ViewGroup _media_pane = null;
private MediaModeManager _media_manager = null;

// In handle_event_key():
case SWITCH_MEDIA:
  if (_config.media_enabled) {
    if (_media_manager == null)
      _media_manager = MediaModeManager.getInstance(this);
    if (_media_pane == null)
      _media_pane = _media_manager.createMediaPane(_keyboard_container_view);
    setInputView(_media_pane);
  }
  break;

case SWITCH_BACK_MEDIA:
  setInputView(_keyboard_container_view);
  break;
```

#### 3.1.3 Create Config Options
**File**: `srcs/juloo.keyboard2/Config.java`

Add media-related configuration:
```java
public boolean media_enabled = false;
public boolean media_giphy_enabled = false;
public boolean media_tenor_enabled = false;
public String giphy_api_key = "";
public String tenor_api_key = "";
public int gif_max_frames = 15;
public int gif_fps = 10;
```

**File**: `res/xml/preferences.xml` (create or modify)

Add preferences UI:
- Toggle: Enable media features
- Toggle: Enable Giphy integration
- Toggle: Enable Tenor integration
- Text input: Giphy API key
- Text input: Tenor API key
- Slider: Max GIF frames (5-30)
- Slider: GIF FPS (5-15)

---

### Phase 2: Media Mode Manager

#### 3.2.1 Create MediaModeManager.java
**File**: `srcs/juloo.keyboard2/media/MediaModeManager.java`

```java
public class MediaModeManager {
  private static MediaModeManager _instance = null;
  private Context _context;
  private boolean _initialized = false;
  
  // Lazy-loaded components
  private GifEncoder _gif_encoder = null;
  private StickerStore _sticker_store = null;
  private GiphyClient _giphy_client = null;
  private TenorClient _tenor_client = null;
  
  private MediaModeManager(Context ctx) {
    _context = ctx.getApplicationContext();
  }
  
  public static MediaModeManager getInstance(Context ctx) {
    if (_instance == null)
      _instance = new MediaModeManager(ctx);
    return _instance;
  }
  
  // Lazy initialization methods
  public GifEncoder getGifEncoder() {
    if (!_initialized || _gif_encoder == null)
      initializeGifEncoder();
    return _gif_encoder;
  }
  
  public StickerStore getStickerStore() {
    if (!_initialized || _sticker_store == null)
      initializeStickerStore();
    return _sticker_store;
  }
  
  public GiphyClient getGiphyClient() {
    if (!_initialized || _giphy_client == null)
      initializeGiphyClient();
    return _giphy_client;
  }
  
  public void initialize() {
    // Initialize all components
    // Called only when user enables media features
  }
  
  public void cleanup() {
    // Release resources when media pane is closed
    if (_gif_encoder != null)
      _gif_encoder.release();
  }
}
```

---

### Phase 3: GIF Creation Module

#### 3.3.1 Create GifEncoder.java
**File**: `srcs/juloo.keyboard2/media/gif/GifEncoder.java`

Use existing library or implement lightweight encoder:
```java
public class GifEncoder {
  private int _width, _height, _fps, _maxFrames;
  private List<Bitmap> _frames = new ArrayList<>();
  private boolean _isRecording = false;
  private Handler _background_handler;
  private ExecutorService _encoder_executor;
  
  public void startRecording(int width, int height) {
    _frames.clear();
    _isRecording = true;
  }
  
  public void addFrame(Bitmap frame) {
    if (!_isRecording) return;
    _frames.add(frame.copy());
    
    if (_frames.size() >= _maxFrames)
      stopRecording();
  }
  
  public void stopRecording() {
    _isRecording = false;
    // Encode in background thread
    _encoder_executor.submit(() -> {
      byte[] gif_data = encodeGif(_frames);
      _callback.onGifEncoded(gif_data);
    });
  }
  
  public void release() {
    _frames.clear();
    _encoder_executor.shutdown();
  }
}
```

#### 3.3.2 Create GifPreviewView.java
**File**: `srcs/juloo.keyboard2/media/gif/GifPreviewView.java`

UI for previewing and sending GIFs:
- ImageView for GIF preview
- "Send" button (inserts GIF as file path or base64)
- "Discard" button
- "Retry" button

---

### Phase 4: Data Management & Favorites

#### 3.4.1 Create MediaStorage.java (Implemented)
**File**: `srcs/juloo.keyboard2/media/MediaStorage.java`

Instead of just stickers, we built a universal `MediaStorage` that manages both Favorites and Recents (History) for both GIFs and Stickers using `SharedPreferences` and `Gson`.
- **Lists Managed**: `KEY_FAVORITES_GIF`, `KEY_FAVORITES_STICKER`, `KEY_RECENTS_GIF`, `KEY_RECENTS_STICKER`.
- **Search History**: Added `KEY_SEARCH_HISTORY` to store up to 5 recent search queries.
- **Data Mutability**: Ensured JSON lists returned from Gson are explicitly wrapped in `new ArrayList<>(list)` to prevent `UnsupportedOperationException` when modifying data during touch events.

#### 3.4.2 Search History Implementation (Implemented)
**File**: `srcs/juloo.keyboard2/media/MediaSearchBarView.java`

- **IME Conflict Resolution**: We discovered that using `AutoCompleteTextView` inside a keyboard (`InputMethodService`) causes severe focus and IME looping conflicts. 
- **Button-based History**: To solve this, we implemented a custom search history UI that injects history items as a list of `Button`s directly into the search results container when the query is empty.

---

### Phase 5: Network Integration

#### 3.5.1 Create ApiKeyManager.java
**File**: `srcs/juloo.keyboard2/media/network/ApiKeyManager.java`

Secure storage and validation of API keys:
```java
public class ApiKeyManager {
  private SharedPreferences _prefs;
  
  public String getGiphyApiKey() {
    return _prefs.getString("giphy_api_key", "");
  }
  
  public boolean isGiphyConfigured() {
    String key = getGiphyApiKey();
    return !key.isEmpty() && validateKey(key, Service.GIPHY);
  }
  
  public void setGiphyApiKey(String key) {
    _prefs.edit().putString("giphy_api_key", key).apply();
  }
}
```

#### 3.5.2 Create GiphyClient.java
**File**: `srcs/juloo.keyboard2/media/network/GiphyClient.java`

```java
public class GiphyClient {
  private static final String BASE_URL = "https://api.giphy.com/v1/gifs";
  private OkHttpClient _client;
  private ApiKeyManager _api_key_manager;
  private ImageCache _cache;
  
  public void search(String query, Callback callback) {
    // Only initializes network on first call
    if (_client == null)
      _client = new OkHttpClient();
    
    // Perform search
  }
  
  public void trending(Callback callback) {
    // Get trending GIFs
  }
}
```

#### 3.5.3 Create ImageDownloader.java
**File**: `srcs/juloo.keyboard2/media/network/ImageDownloader.java`

Handles image downloading with caching:
- LRU cache for downloaded images
- Disk cache for persistence
- Background downloading

---

### Phase 6: UI Layouts & Interaction

#### 3.6.1 Create Media Pane Layout (Implemented & Modified)
**File**: `res/layout/media_pane.xml`

We simplified the layout from the original design to better fit the keyboard form factor:
- **Removed Tabs**: Switched to a single `FrameLayout` containing the `GridView`.
- **Header Navigation**: Instead of `TabHost`, we use a top header with `Back` and `Search` buttons, and a category `Spinner` ("Favorit", "Terakhir Digunakan", "Semua", "Reaksi", etc.).
- **Mode Toggle**: Added toggle buttons for GIF and Sticker modes directly in the layout.
- **Search Bar**: Extracted to `MediaSearchBarView` to manage focus, keyboard state, and search history efficiently without overlapping the main grid.

#### 3.6.2 GridView Touch Event Fixes (Implemented)
During development, we encountered two significant framework quirks with `AbsListView`/`GridView`:
1. **Touch Conflict during `notifyDataSetChanged`**: Using `post()` is sometimes necessary to defer data changes (like deleting a favorite) until the user's finger has fully released the long press.
2. **Infinite Layout Loops**: When displaying small local lists (like Favorites or Recents), the `onScroll` listener's "load more" logic would trigger repeatedly. We fixed this by specifically disabling pagination (`!_isLoading`) for `"favorites"` and `"recents"` categories, preventing the UI from locking up and swallowing touch events.

#### 3.6.2 Add Dimensions
**File**: `res/values/dimens.xml`

```xml
<dimen name="media_pane_height">250dp</dimen>
<dimen name="sticker_size">64dp</dimen>
<dimen name="gif_preview_height">150dp</dimen>
```

---

### Phase 7: Manifest & Permissions

#### 3.7.1 Update AndroidManifest.xml
**File**: `AndroidManifest.xml`

Network permissions already exist, but add documentation:
```xml
<!-- INTERNET and ACCESS_NETWORK_STATE already declared -->
<!-- Used ONLY when media features are enabled and configured -->
```

Consider adding optional permission for camera (if screen capture needs it):
```xml
<uses-permission android:name="android.permission.CAMERA" 
  android:required="false"/>
```

---

## 4. Performance Optimization Strategies

### 4.1 Lazy Loading Implementation

```java
// Pattern for all heavy components
public class HeavyComponent {
  private static volatile HeavyComponent _instance = null;
  private boolean _initialized = false;
  
  public static HeavyComponent getInstance(Context ctx) {
    if (_instance == null) {
      synchronized (HeavyComponent.class) {
        if (_instance == null)
          _instance = new HeavyComponent(ctx.getApplicationContext());
      }
    }
    return _instance;
  }
  
  private void ensureInitialized() {
    if (!_initialized) {
      initialize();
      _initialized = true;
    }
  }
}
```

### 4.2 Background Processing

All CPU-intensive operations run on background threads:
- GIF encoding → `ExecutorService`
- Image downloading → OkHttp's async calls
- Sticker loading → `AsyncTask` or `WorkManager`

### 4.3 Memory Management

```java
public void onLowMemory() {
  if (_gif_encoder != null)
    _gif_encoder.clearFrames();
  if (_image_cache != null)
    _image_cache.evictAll();
}

public void onPause() {
  // Release heavy resources when media pane is hidden
  cleanup();
}
```

### 4.4 Caching Strategy

Three-tier caching:
1. **Memory Cache**: LRU cache for recently used images (5-10MB limit)
2. **Disk Cache**: Persistent storage for downloaded content
3. **Request Cache**: Deduplicate identical API requests

---

## 5. Privacy & Security

### 5.1 User Consent Flow

1. First-time enablement shows clear dialog:
   - "Media features require network access"
   - "Giphy/Tenor will receive your search queries"
   - "API keys stored locally"

2. Per-service opt-in:
   - Giphy: Separate toggle
   - Tenor: Separate toggle
   - Local-only mode available

### 5.2 API Key Management

- Keys stored in `SharedPreferences` (encrypted if possible)
- Users provide their own keys (no bundled keys)
- Clear instructions for obtaining keys
- Validation before saving

### 5.3 Data Minimization

- No analytics or telemetry added
- Search queries sent only to chosen service
- No persistent logging of user activity
- Optional: Local-only mode with no network

---

## 6. Configuration & Settings

### 6.1 Preferences XML

**File**: `res/xml/preferences_media.xml`

```xml
<PreferenceScreen>
  <SwitchPreferenceCompat
    android:key="media_enabled"
    android:title="Enable Media Features"
    android:summary="GIF creation, stickers, and online search"
    android:defaultValue="false"/>
  
  <PreferenceCategory android:title="GIF Settings">
    <SeekBarPreference
      android:key="gif_max_frames"
      android:title="Max Frames"
      android:max="30"
      android:min="5"
      android:defaultValue="15"/>
    <SeekBarPreference
      android:key="gif_fps"
      android:title="FPS"
      android:max="15"
      android:min="5"
      android:defaultValue="10"/>
  </PreferenceCategory>
  
  <PreferenceCategory android:title="Online Services">
    <SwitchPreferenceCompat
      android:key="media_giphy_enabled"
      android:title="Enable Giphy"
      android:dependency="media_enabled"/>
    <EditTextPreference
      android:key="giphy_api_key"
      android:title="Giphy API Key"
      android:dependency="media_giphy_enabled"/>
    
    <SwitchPreferenceCompat
      android:key="media_tenor_enabled"
      android:title="Enable Tenor"
      android:dependency="media_enabled"/>
    <EditTextPreference
      android:key="tenor_api_key"
      android:title="Tenor API Key"
      android:dependency="media_tenor_enabled"/>
  </PreferenceCategory>
</PreferenceScreen>
```

---

## 7. Testing Strategy

### 7.1 Unit Tests
- GIF encoder output validation
- Sticker pack parsing
- API client response handling

### 7.2 Integration Tests
- Media pane lifecycle
- Lazy initialization timing
- Memory leak detection

### 7.3 Performance Tests
- Launch time comparison (with/without media enabled)
- Memory profiling during GIF encoding
- Network request latency

### 7.4 User Testing
- Accessibility compliance
- One-handed usability
- Discoverability of features

---

## 8. Migration Path

### 8.1 Existing Users
- Default: Media features **disabled**
- No changes to existing behavior
- Optional notification about new features

### 8.2 New Users
- Welcome screen mentions optional media features
- Setup wizard can enable during initial configuration

---

## 9. Future Enhancements

### 9.1 Potential Additions
- Custom sticker pack creation
- GIF editing (crop, trim, add text)
- More service integrations (Gfycat, Imgur)
- AR stickers (camera-based)
- Voice-to-sticker search

### 9.2 Dynamic Feature Modules
Consider splitting into Android App Bundle dynamic features:
- `media-gif` module
- `media-sticker` module
- `media-network` module

Users download only what they need.

---

## 10. File Checklist

### New Files to Create
- [ ] `srcs/juloo.keyboard2/media/MediaModeManager.java`
- [ ] `srcs/juloo.keyboard2/media/MediaPaneView.java`
- [ ] `srcs/juloo.keyboard2/media/gif/GifEncoder.java`
- [ ] `srcs/juloo.keyboard2/media/gif/VideoToGifConverter.java`
- [ ] `srcs/juloo.keyboard2/media/gif/GifConfig.java`
- [ ] `srcs/juloo.keyboard2/media/gif/GifPreviewView.java`
- [ ] `srcs/juloo.keyboard2/media/sticker/StickerPack.java`
- [ ] `srcs/juloo.keyboard2/media/sticker/StickerStore.java`
- [ ] `srcs/juloo.keyboard2/media/sticker/StickerGridView.java`
- [ ] `srcs/juloo.keyboard2/media/sticker/StickerPagerAdapter.java`
- [ ] `srcs/juloo.keyboard2/media/network/GiphyClient.java`
- [ ] `srcs/juloo.keyboard2/media/network/TenorClient.java`
- [ ] `srcs/juloo.keyboard2/media/network/ApiKeyManager.java`
- [ ] `srcs/juloo.keyboard2/media/network/ImageDownloader.java`
- [ ] `srcs/juloo.keyboard2/media/network/ImageCache.java`
- [ ] `res/layout/media_pane.xml`
- [ ] `res/xml/preferences_media.xml`

### Modified Files
- [ ] `srcs/juloo.keyboard2/KeyValue.java` (add MEDIA events)
- [ ] `srcs/juloo.keyboard2/Keyboard2.java` (add media pane handling)
- [ ] `srcs/juloo.keyboard2/Config.java` (add media config options)
- [ ] `srcs/juloo.keyboard2/SettingsActivity.java` (add media preferences)
- [ ] `AndroidManifest.xml` (document permissions)
- [ ] `build.gradle.kts` (add dependencies)
- [ ] `res/values/dimens.xml` (add media dimensions)
- [ ] `res/values/strings.xml` (add media strings)

### Dependencies to Add (build.gradle.kts)
```kotlin
implementation("com.squareup.okhttp3:okhttp:4.12.0")
implementation("com.github.bumptech.glide:glide:4.16.0")
implementation("com.google.code.gson:gson:2.11.0")
// Optional: GIF encoding library
// implementation("com.github.AlexSamoilov:AndroidGifEncoder:1.0.0")
```

---

## 11. Timeline Estimate

| Phase | Description | Estimated Time |
|-------|-------------|----------------|
| 1 | Foundation & Infrastructure | 2-3 days |
| 2 | Media Mode Manager | 1-2 days |
| 3 | GIF Creation Module | 3-4 days |
| 4 | Sticker Management | 2-3 days |
| 5 | Network Integration | 3-4 days |
| 6 | UI Layouts | 2 days |
| 7 | Testing & Polish | 3-4 days |
| **Total** | | **16-22 days** |

---

## 12. Risks & Mitigations

| Risk | Impact | Mitigation |
|------|--------|------------|
| Performance degradation | High | Strict lazy loading, thorough profiling |
| Privacy concerns | High | Opt-in only, clear disclosures, local mode |
| Increased APK size | Medium | Use ProGuard, consider dynamic features |
| API rate limits | Low | User-provided keys, caching, error handling |
| Maintenance burden | Medium | Modular design, clear documentation |

---

## Conclusion

This blueprint provides a comprehensive plan for adding GIF sticker and animation features to Unexpected Keyboard while maintaining the app's core values of performance and privacy. The modular, lazy-loaded architecture ensures that the features only consume resources when actively used, and the opt-in nature respects user choice.

The implementation can be done incrementally, starting with local GIF creation and stickers, then optionally adding network integrations based on user demand.
