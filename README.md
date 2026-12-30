# NİKO AI

## Quruluş
- index.html: tam ekran 3D interfeys (WebGL), söhbət, mikrofon
- app.py: Flask server (AI, nitqi mətnə çevirmə, səsləndirmə)
- *.java, AndroidManifest.xml, apk.yml: Android tətbiqi

## Render
Build: `pip install -r requirements.txt`
Start: `gunicorn app:app --timeout 120`

## Environment (açarlar yalnız burada saxlanır)
- APP_PASSWORD (mütləq), GROQ_API_KEY (mütləq, mikrofon üçün də)
- İstəyə görə: GEMINI_API_KEY, DEEPSEEK_API_KEY, OPENAI_API_KEY
- Canlı səs: FISH_API_KEY, istəyə görə FISH_VOICE_ID
- Premium səs: ELEVENLABS_API_KEY, ELEVENLABS_VOICE_ID

## Ehtiyat keçid
AI: Groq -> Gemini -> DeepSeek -> OpenAI (açarı olmayan ötürülür).
Səs: seçilən xidmət alınmasa -> Microsoft -> Google TTS -> telefonun səsi.
Səbəblər Render log-unda görünür, istifadəçiyə göstərilmir.

İnternet lazımdır: tətbiq oflayn işləmir.

## APK
.github/workflows/apk.yml -> Actions. KEYSTORE_B64 secret imzanı sabit saxlayır, repo Private olmalıdır.
