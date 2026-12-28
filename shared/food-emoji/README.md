# Emojis for barcode and manual foods

Barcode lookups give a food the stand-in 🏷️, and foods entered by hand have no emoji. With
Settings → Automatic Food Emojis on (the default), both apps find one after the food is logged.

## Rules

1. The food is saved at once, as before. The emoji follows in the background, one food at a time.
2. Only a barcode or manual food without a photo, and without an emoji of its own, gets one.
   It must still be in the diary, under the same name and still without an emoji, when the
   emoji arrives. Food logged earlier is left alone.
3. The emoji comes from the first of these that has one:
   1. the newest food in the diary with the same name;
   2. the AI the user chose for text: one request with nothing but the name, one try, 15 seconds,
      no backups. The answer counts only when it is exactly one emoji. **Hosted AI is never asked,
      as each request would use one of the user's scans or actions**; an iPhone with Apple
      Intelligence asks that instead;
   3. the word list below.
4. Whatever fails, fails silently, and the food keeps what it had.
5. It is not an edit of the food: Apple Health and Health Connect are not written again.

The name can come from a product database, so it goes into the prompt (`food.logged_emoji` in
`ai_prompts.json`) as one line of at most 100 characters.

## Word list

`ios/calorietracker/Resources/SharedAI/food_emojis.json`, bundled by both apps, has 122 emojis
with their words in the 20 app languages. Its order is the order of the emoji grid in Edit Food.

- Names and words are compared in lowercase, without accents and with dashes as spaces.
- A word must stand on its own: "pineapple" has no "apple". Chinese, Japanese and Korean don't
  put spaces between words, so there a word may touch others, unless it is a single character.
- The longest word wins; of two equally long ones, the later in the name.
- A word in several languages goes to the app's language, then English, then the first in the list.
- Words of up to three letters count only in the app's language and in English.

`examples.json` has the cases both apps are tested with (`FoodEmojiParityTests`,
`FoodEmojiParityTest`).
