# Omni Browser 0.1 (Android)

เบราว์เซอร์ส่วนตัวสำหรับ Android · ทุกอย่างเก็บไว้ในเครื่องคุณ

Omni คือเบราว์เซอร์ Android แบบใช้ส่วนตัวที่สร้างบน **Android System WebView**
จุดเด่นคือ **แก้ไข/ซ่อน element ของเว็บไซต์ได้เองรายเว็บ** (hide, remove, แก้ข้อความ,
ย้ายตำแหน่ง, ปรับขนาด, เปลี่ยนสี), **Tab Group** ที่ตั้งชื่อ/เลือกสี/ล็อก/บุ๊กมาร์กทั้งกลุ่มได้,
**บุ๊กมาร์ก**, **ตัวบล็อกโฆษณาแบบ uBlock/Adblock list** และ **สำรอง/กู้คืนข้อมูลทั้งหมด**
เป็นไฟล์ JSON ในเครื่อง

> เวอร์ชันนี้คือ **0.1** — APK ถูก build และแนบไว้ใน GitHub Release `v0.1.0`
> (`OmniBrowser-0.1-release.apk` และ `OmniBrowser-0.1-debug.apk`)

---

## 1. ฟีเจอร์ที่มีในเวอร์ชันนี้

| ระบบ | รายละเอียด |
| --- | --- |
| ท่องเว็บ | WebView เต็มรูปแบบ, แถบที่อยู่ + ค้นหา, back/forward/reload, เปิดลิงก์ใหม่เป็นแท็บ, ดาวน์โหลดผ่าน DownloadManager, JS dialogs, SSL warning, จัดการ `intent:`/`mailto:`/`tel:` ให้แอปอื่น |
| แท็บ | เปิด/ปิด/สลับ/ย้ายแท็บ, จำแท็บข้ามการปิดแอปและอัปเดตแอป |
| Tab Group | ตั้งชื่อ, เลือกสี (9 สี), เพิ่ม/ถอดแท็บ, ย้ายแท็บข้ามกลุ่ม, **ล็อกกลุ่ม**, **บุ๊กมาร์กทั้งกลุ่ม** แล้วกู้คืนภายหลัง |
| บุ๊กมาร์ก | เพิ่ม/แก้ชื่อ/ลบ/เปิด, แสดงบนหน้า start page, แยกส่วน “Saved tab groups” |
| Element rules | เลือก element ในหน้าเว็บด้วย picker, ซ่อน, ลบออกจาก DOM, แก้ข้อความ, ย้าย (X/Y), ปรับขนาด (W/H), เปลี่ยนสี/ฟอนต์/พื้นหลัง ผ่าน CSS declarations |
| Stable-ID blocking | กฎแบบผูกกับ id จริงของ: YouTube video id, Danbooru post id, Reddit post id (`t3_…`), WTR-Lab novel/chapter id |
| จัดการกฎ | ดูรวมตามเว็บ, เปิด/ปิดสวิตช์, แก้ไข, พรีวิว (ไฮไลต์สีเขียวในหน้าเว็บ), ลบ, เพิ่มเองด้วย selector |
| ตัวบล็อกโฆษณา | บล็อกระดับ network (`shouldInterceptRequest`), โหลด list ในรูปแบบ uBlock/Adblock/hosts, cosmetic filter `domain##selector`, เพิ่ม domain ที่ต้องการบล็อกเอง |
| Extensions | นำเข้า Chrome extension แบบ `.zip` (content script js/css ตาม match pattern + `chrome.storage.local` ผ่าน bridge) — ดูข้อจำกัดด้านล่าง |
| สำรองข้อมูล | Export/Import ผ่าน SAF (เลือกไฟล์เองได้), backup อัตโนมัติทุก 12 ชม. ในเครื่อง, กู้คืนจาก backup ในเครื่องได้ |
| ความเป็นส่วนตัว | ไม่มี analytics, ไม่มี cloud, ไม่มี network อื่นนอกจากเว็บที่คุณเปิด |

---

## 2. Element customization ทำอย่างไร

1. เปิดเว็บที่ต้องการ แล้วกดปุ่ม **crosshair** (จุดเล็ง) ที่แถบล่าง หรือเมนู → *Pick element on page*
2. แตะ element ที่ต้องการ → มีแผงขึ้นจากด้านล่างพร้อม selector, ขนาด และข้อความ
3. เลือกอย่างใดอย่างหนึ่ง
   - **Hide this element** — ซ่อน (ยังกินพื้นที่)
   - **Remove it from the page** — ลบออกจาก DOM
   - **Edit text, size, position or colours…** — เปิดหน้าตั้งค่าละเอียด

ถ้า element อยู่ในบริบทที่รู้จัก (วิดีโอ YouTube, โพสต์ Danbooru, โพสต์ Reddit,
หน้า WTR-Lab) จะมีสวิตช์ **Use stable id** ให้ผูกกฎกับ id ของรายการนั้นแทน selector
ซึ่งทนต่อการเปลี่ยนหน้าของเว็บมากกว่า

กฎที่บันทึกแล้วจะถูกนำไปใช้ทุกครั้งที่เปิดเว็บนั้น (ฉีดตอน `onPageStarted` และ
`onPageFinished` พร้อม `MutationObserver` สำหรับเนื้อหาที่โหลดแบบ lazy)

### ข้อควรรู้

- **เว็บเปลี่ยนโครงสร้างได้ตลอด** — selector อาจเลิกตรงกับ element เดิม ต้องเปิดกฎแล้ว pick ใหม่
- การแก้ไขมีผลกับ **เบราว์เซอร์นี้เครื่องนี้เท่านั้น** ไม่ได้แก้เว็บจริงและไม่กระทบผู้ใช้คนอื่น
- กฎทั้งหมดเป็น JSON อ่าน/ลบได้จากหน้า *Element rules* หรือไฟล์ `rules.json` ใน backup

---

## 3. Chrome extension: ทำได้แค่ไหน

WebView ของ Android **ไม่ใช่ Chromium เต็มตัว** จึงไม่มี extension runtime
(background service worker, `chrome.webRequest`, `declarativeNetRequest`, devtools ฯลฯ)
Omni จึงทำ “extension bridge” ที่รองรับส่วนที่ปลอดภัยและคาดเดาผลได้:

| รองรับ | ไม่รองรับ |
| --- | --- |
| `manifest.json` (MV2/MV3) parsing | Background page / service worker |
| `content_scripts` (js + css, `matches`, `run_at`) | `webRequest` / `declarativeNetRequest` |
| `chrome.storage.local` (จำกัด 1 MB ต่อ extension) | `chrome.tabs`, `chrome.cookies`, `chrome.downloads` |
| `chrome.runtime.sendMessage` (ตอบกลับว่าไม่มี receiver) | `nativeMessaging`, `debugger`, `proxy` |
| `chrome.i18n.getMessage` แบบ fallback | popup UI / options page |

**uBlock Origin ใช้งานเป็น extension ไม่ได้** แต่เลือก *Ad & tracker filters → Import*
แล้วโหลด filter list ของ uBlock ได้ (รองรับ `||domain^`, hosts file, `domain##selector`)
ซึ่งให้ผลการบล็อกในระดับที่ WebView ทำได้จริง

ติดตั้ง: *Extensions → Import extension (.zip)* (ไฟล์ zip ที่มี `manifest.json` อยู่ข้างใน)

---

## 4. Tab Group

- สร้างกลุ่มใหม่: *Tabs & groups → New group* (ตั้งชื่อ + เลือกสี)
- แตะชื่อกลุ่ม = เข้ากลุ่ม, ปุ่มกุญแจ = ล็อก/ปลดล็อก, ปุ่ม ⋮ = เปลี่ยนชื่อ/สี, เพิ่มแท็บ,
  บุ๊กมาร์กกลุ่ม, ปิดแท็บทั้งหมด, ลบกลุ่ม
- ล็อกกลุ่มแล้วจะ **ปิดแท็บ/ย้ายแท็บ/ลบกลุ่ม/เปลี่ยนชื่อ-สีไม่ได้** จนกว่าจะปลดล็อก
  (เป็นการกันมือลั่น **ไม่ใช่การเข้ารหัส** ข้อมูลยังอ่านได้จาก backup/ไฟล์)
- **Bookmark this group** จะเก็บ snapshot ชื่อ+สี+URL ของทุกแท็บไว้ใน
  *Bookmarks → Saved tab groups* กด **Restore** เพื่อสร้างกลุ่มนั้นกลับมา

---

## 5. Backup / Restore (ข้อมูลอยู่ใน local storage ของแอป)

ทุกอย่างเก็บใน `filesDir` ของแอป (private storage, แอปอื่น/เว็บอ่านไม่ได้):

```
settings.json      ค่าตั้งแอป
tabs.json          แท็บ + กลุ่ม + แท็บที่เลือกอยู่
bookmarks.json     บุ๊กมาร์ก + saved tab groups
rules.json         element rules ทั้งหมด
lists/*.txt        filter list ที่นำเข้า (uBlock/Adblock/hosts)
extensions/<id>/   ไฟล์ extension ที่ติดตั้ง
ext_storage/*.json storage ของแต่ละ extension
backups/*.json     backup ในเครื่อง
```

- **Export backup to a file…** เขียน JSON ก้อนเดียวไปยังที่ที่คุณเลือก (Downloads, USB, SD, cloud folder)
- **Import backup from a file…** กู้คืนทั้งหมด (แทนที่ข้อมูลปัจจุบัน)
- **Create local backup now / Local backups** เก็บในเครื่อง สูงสุด 8 ชุด, อัตโนมัติทุก 12 ชั่วโมง (ปิดได้)
- ไฟล์ backup เป็น JSON ธรรมดา เปิดอ่านด้วย text editor ได้ และเก็บทุกอย่างรวมถึง rules

---

## 6. ความปลอดภัย / ถือว่าเว็บเป็น untrusted

- หน้าเว็บคุยกับแอปได้ผ่าน bridge ชื่อ `OmniBridge` เท่านั้น
  - ตรวจ `origin` ของข้อความว่าตรงกับหน้าปัจจุบัน
  - จำกัดขนาดข้อความ, parse JSON แบบมี guard
  - ข้อความประเภท `pick` รับเฉพาะตอนผู้ใช้กด picker จริง
  - ข้อความของ extension เข้าถึงได้เฉพาะ storage ของ extension ตัวเอง (ไม่เกิน 1 MB)
- ไม่มี API ใดใน bridge ที่อ่านแท็บ/บุ๊กมาร์ก/กฎ/backup ของแอป
- selector ถูกตรวจก่อนสร้าง CSS (`{`, `}`, `@`, `\` ถูกปฏิเสธ), CSS declarations
  ถูกแปลงเป็น property/value และปฏิเสธ `url()`, `expression()`, `javascript:`, `@import`
- ไม่มี `addJavascriptInterface` (ใช้ `WebMessageListener` ที่มี origin allow-list) —
  ถ้า WebView เก่ากว่า 88 จะปิด picker/extension storage อย่างปลอดภัย

---

## 6.5 การตรวจสอบ (tests)

- `app/src/test/java/com/omni/browser/RuleLogicTest.kt` — unit tests บน JVM (รันใน CI ทุก build):
  การ match host/ซับโดเมน, JSON round-trip ของกฎ, การกรอง CSS declarations ที่อันตราย,
  การปฏิเสธ selector ที่ inject CSS ได้, การสร้างสคริปต์
- `tools/rules-test/` — ทดสอบระดับ DOM ด้วย jsdom: ยิงสคริปต์กฎจริงเข้าไปในหน้า HTML จำลอง
  ของ YouTube / Danbooru / Reddit / WTR-Lab และทดสอบ picker (คลิก → ได้ selector ที่ match จริง)

```bash
cd tools/rules-test && npm install && npm test   # 23 checks
```

---

## 7. Build & Release

โปรเจกต์ build ด้วย CI (GitHub Actions) เพราะ image ที่ใช้เขียนโค้ดไม่มี Android SDK

- Workflow: `.github/workflows/build.yml`
- ทุก push จะ build `assembleDebug` + `assembleRelease`
- APK ถูกอัปโหลดเป็น artifact และแนบใน release `v0.1.0`
- keystore สำหรับ release อยู่ใน `keystore/omni-release.jks` (รหัส `omni-browser`, alias `omni`)
  เพื่อให้ติดตั้งทับเวอร์ชันก่อนหน้าได้ — **ถ้าจะแจกจ่ายสาธารณะควรเปลี่ยน keystore**

build ในเครื่อง (ต้องมี JDK 17 + Android SDK 35):

```bash
./gradlew :app:assembleRelease
# APK: app/build/outputs/apk/release/app-release.apk
```

ติดตั้ง: เปิด `OmniBrowser-0.1-release.apk` บนเครื่อง แล้วอนุญาต “ติดตั้งจากแหล่งที่ไม่รู้จัก”

---

## 8. โครงสร้างโค้ด

```
app/src/main/java/com/omni/browser/
  MainActivity.kt              เบราว์เซอร์หลัก, WebView, picker bridge, เมนู
  OmniApp.kt
  browser/Blocker.kt           network + cosmetic blocking, import filter lists
  browser/RuleScript.kt        สร้าง JS ที่ใช้กฎในหน้าเว็บ (validated)
  browser/PickerScript.kt      in-page element picker
  browser/ExtensionsRepository.kt  manifest parsing, content scripts, storage
  browser/StartPage.kt         หน้าเริ่มต้น (สร้างในเครื่อง)
  data/Store.kt                atomic JSON persistence
  data/Models.kt               TabGroup, BrowserTab, Bookmark, GroupSnapshot, SiteRule
  data/*Repository.kt          tabs, bookmarks, rules, settings
  data/BackupManager.kt        export/import/local backups
  ui/TabsActivity.kt           จัดการกลุ่ม + แท็บ (ล็อก/สี/บุ๊กมาร์กกลุ่ม)
  ui/BookmarksActivity.kt      บุ๊กมาร์ก + saved groups
  ui/RulesActivity.kt          รายการกฎทั้งหมด
  ui/RuleEditorActivity.kt     แก้ไขกฎ (hide/remove/text/css/move/resize)
  ui/ExtensionsActivity.kt     ติดตั้ง/เปิด-ปิด/ลบ extension
  ui/FiltersActivity.kt        filter lists + manual domain blocks
  ui/SettingsActivity.kt       ค้นหา, backup/restore, ล้างข้อมูล, about
```

---

## 9. ข้อจำกัดที่รู้ตัว (ตามจริง)

- ไม่สามารถรัน Chrome extension เต็มรูปแบบได้ (ข้อจำกัดของ WebView ไม่ใช่ของแอป)
- ไม่มี sync ข้ามเครื่อง (ตาม requirement: เก็บใน local storage เท่านั้น) — ใช้ backup ไฟล์ย้ายเครื่อง
- WebView ไม่รองรับส่วนขยาย `:has()` บนเครื่องที่ WebView เก่ามาก; typed matchers จึงใช้ JS ค้นหาแทน
- กฎของ element ที่ถูก inject เข้า Shadow DOM จะไม่ทำงาน (ข้อจำกัดของ `querySelectorAll`)
- ยังไม่มีคำค้นหาในหน้า (find in page), ผังประวัติ, และการซิงก์

## 10. Roadmap 0.2 (ถ้าต้องการ)

- find in page + reader mode
- import จาก Chrome bookmarks HTML
- ตัวแก้ไข CSS แบบเป็นมิตร (color picker, slider) แทนการพิมพ์ declarations
- จัดการหลาย selector ต่อกฎ + กฎซ่อนโฆษณาเฉพาะเว็บ
- widget/ทางลัดเปิดกลุ่มโปรด
