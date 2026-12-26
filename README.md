# NİKO AI

## 1. Server (Render)
1. console.groq.com saytında API açarı yaradın.
2. apk.yml-dən başqa bütün faylları GitHub repo-nun əsas qovluğuna yükləyin.
3. render.com → New → Web Service → repo.
   Build: `pip install -r requirements.txt`  Start: `gunicorn app:app`
4. Environment: `GROQ_API_KEY`, `APP_PASSWORD` (özünüz seçin).

## 2. APK
1. GitHub → Add file → Create new file → ad: `.github/workflows/apk.yml`
2. apk.yml mətnini köçürüb yadda saxlayın.
3. Actions → APK → yaşıl işarədən sonra niko-apk yükləyin, açıb quraşdırın.
4. Tətbiqdə Render ünvanını, sonra Parametrlərdə parolu yazın.

API açarını və parolu GitHub-a yazmayın.

## Arxa plan və kilid ekranı
Parametrlər → Arxa plan “Hey Niko” → Yanılı → Yadda saxla. “Digər tətbiqlərin üstündə göstər” icazəsini verin.
Xiaomi: tətbiq məlumatı → Batareya: məhdudiyyətsiz, Avtomatik başlama, Kilid ekranında göstər.

## Enpe səsləri (türk dili)
Render → Settings:
Build: `pip install -r requirements.txt -r requirements-enpe.txt`
Start: `gunicorn app:app --timeout 120`
Sonra tətbiqdə Parametrlər → Səs → Enpe.
Pulsuz planda çox gec danışa bilər. Əvvəlki səsə qayıtmaq üçün Səs → Kişi/Qadın.
Səslər: Enpe AI TTS (Apache-2.0); vocoder Vocos (MIT); məlumat dəstləri CC BY 4.0.

## Yazgı səsləri (ən təbii, türk dili)
Render-in pulsuz planına sığmır, ona görə ayrıca işə salınır.
1. Telefonda colab.research.google.com → yeni notebook → yazgi_colab.txt mətnini yapışdırıb işə salın.
2. Çıxan https://....trycloudflare.com linkini Render → Environment → YAZGI_URL-ə yazın.
3. Tətbiqdə Parametrlər → Səs → Yazgı.
Colab bağlananda səs adi səsə qayıdır; növbəti dəfə yeni link yazılmalıdır. Linki heç kimə verməyin.

## Bu versiyada yoxdur
üzən pəncərə, bildirişlər, Firebase, FREE/PRO, ödəniş, admin panel, şəkil/PDF, Gmail.
