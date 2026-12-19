# Neon Keyboard

Своя клавиатура для Android: RU/EN, неоновая тема, shift/caps, повтор backspace.

## Как собрать APK прямо с телефона
1. Создай репозиторий на github.com и загрузи в него все файлы из этого архива (распакуй архив, на сайте: Add file -> Upload files; папку .github тоже).
2. Открой вкладку Actions -> Build APK -> Run workflow.
3. Через 3-5 минут скачай артефакт NeonKeyboard-apk, распакуй, установи app-debug.apk.
4. Настройки -> Система -> Язык и ввод -> Экранная клавиатура -> включи Neon Keyboard и выбери её.

## Кастомизация
Цвета, высота клавиш и скругление - в начале файла
app/src/main/java/com/example/neonkb/NeonKeyboardService.kt
