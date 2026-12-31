# راهنمای ساده راه‌اندازی سرور ASA HOKM
**(بدون دانش برنامه‌نویسی — فقط چند دستور کپی/پیست)**

## چرا اول باید VPS بخرید؟
هاست اشتراکی فعلی برای وب‌سایت استاتیک است و نمی‌تواند سرور بازی آنلاین را اجرا کند (بازی آنلاین یک برنامه دائمی روی اینترنت می‌خواهد، مثل یک شعبه همیشه‌باز). راه درست یک **سرور مجازی (VPS)** است.

**مشخصات پیشنهادی شروع:** اوبونتو ۲۲.۰۴ یا ۲۴.۰۴ — حداقل ۱ هسته و ۱ گیگابایت رم (پیشنهاد: ۲ گیگابایت) — از هر ارائه‌دهنده معتبری که SSH می‌دهد (مثلاً Hetzner، یا ارائه‌دهندگان داخلی برای پینگ بهتر بازیکنان ایران).

---

## گام‌های راه‌اندازی (روی VPS، حدود ۱۵ دقیقه)

### گام ۱ — ورود و نصب داکر
با نرم‌افزار SSH (مثل PuTTY در ویندوز) وارد سرور شوید و این دستورات را یکی‌یکی کپی کنید:
```bash
sudo apt update && sudo apt upgrade -y
curl -fsSL https://get.docker.com | sh
sudo usermod -aG docker $USER
```
بعد یک بار از سرور خارج و دوباره وارد شوید (تا دسترسی داکر فعال شود): `exit` و ورود مجدد.

### گام ۲ — انتقال فایل سرور
فایل `ASA-HOKM-SERVER.zip` را داخل سرور آپلود کنید (با همان نرم‌افزار SSH، بخش انتقال فایل). سپس:
```bash
sudo apt install -y unzip
unzip ASA-HOKM-SERVER.zip
cd ASA-HOKM-SERVER
```

### گام ۳ — تنظیم رمزها (فایل .env)
```bash
cp .env.example .env
nano .env
```
داخل فایل، این دو مورد را با مقدار واقعی خودتان عوض کنید (بقیه را دست نزنید):
- `JWT_SECRET=` ← یک رشته تصادفی طولانی (در ترمینال بسازید: `openssl rand -hex 32`)
- `SEED_ADMIN_USER` و `SEED_ADMIN_PASSWORD` ← نام کاربری و رمز مدیر پنل (رمز قوی؛ اولین باری که سرور روشن می‌شود حساب مدیر ساخته می‌شود)

ذخیره در nano: `Ctrl+O` بعد Enter، بعد `Ctrl+X`.

### گام ۴ — روشن‌کردن سرور بازی
```bash
chmod +x scripts/*.sh
./scripts/start.sh
```
اگر پیام ✅ و خروجی `/health` را دیدید، سرور بازی روشن است (فعلاً فقط داخل خود سرور قابل دسترسی است).

### گام ۵ — وصل‌کردن دامنه api.zsastudio.ir
1. وارد پنل دامنه `zsastudio.ir` شوید.
2. یک رکورد جدید بسازید: نوع **A**، نام **api**، مقدار = آی‌پی (IP) سرور، TTL ‏= ‏۳۶۰۰.
3. چند دقیقه صبر کنید تا در اینترنت پخش شود.

### گام ۶ — امنیت HTTPS (قفل سبز)
```bash
sudo apt install -y nginx certbot python3-certbot-nginx
sudo cp nginx-asa-hokm.conf /etc/nginx/sites-available/asa-hokm
sudo ln -s /etc/nginx/sites-available/asa-hokm /etc/nginx/sites-enabled/
sudo certbot --nginx -d api.zsastudio.ir
sudo systemctl reload nginx
```
نکته: در فایل nginx مسیر گواهی SSL باید با مسیری که certbot ساخته یکی باشد؛ certbot معمولاً خودش تنظیمات را کامل می‌کند. اگر خطا دیدید یعنی DNS گام ۵ هنوز پخش نشده — چند دقیقه صبر کنید.

### گام ۷ — بازکردن فایروال (فقط وب)
```bash
sudo ufw allow 22,80,443/tcp
sudo ufw enable
```
(پورت سرور بازی عمداً فقط روی خود سرور باز است و از طریق Nginx در دسترس عموم قرار می‌گیرد.)

---

## کارهای روزمره (همه با یک دستور)
| کار | دستور |
|---|---|
| روشن‌کردن | `./scripts/start.sh` |
| خاموش‌کردن | `./scripts/stop.sh` |
| بکاپ گرفتن | `./scripts/backup.sh` |
| برگرداندن بکاپ | `./scripts/restore.sh backups/asa-hokm-....tar.gz` |
| به‌روزرسانی | `./scripts/update.sh` |
| دیدن وضعیت | `docker compose ps` |

## چک نهایی
- بازی وب: `https://api.zsastudio.ir/play`
- پنل مدیریت: `https://api.zsastudio.ir/admin` (با توکن حساب مدیر وارد شوید)
- سلامت سرور: `https://api.zsastudio.ir/health`

## اگر جایی خطا دیدید
۱) خروجی همان دستور را نگه دارید. ۲) `docker compose logs backend --tail=50` را اجرا کنید. ۳) هر دو خروجی را برای تیم توسعه بفرستید — نیازی به دستکاری کد نیست.
