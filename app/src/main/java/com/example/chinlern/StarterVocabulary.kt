package com.example.chinlern

import org.json.JSONArray

internal object StarterVocabulary {
    val json = """[
          {"id":"water","hanzi":"水","pinyin":"shuǐ","numbered":"shui3","meanings":["вода"],"distractors":["永","冰","泳","求"],"hint":"水 — вода. У 永 есть дополнительная точка сверху.","example":"给我一杯水，好吗？","examplePinyin":"Gěi wǒ yì bēi shuǐ, hǎo ma?","exampleNumbered":"gei3 wo3 yi4 bei1 shui3 hao3 ma5","exampleTranslation":"Можно мне стакан воды?"},
          {"id":"fire","hanzi":"火","pinyin":"huǒ","numbered":"huo3","meanings":["огонь","пламя"],"distractors":["人","大","灭","犬"],"hint":"Две боковые черты напоминают языки пламени.","example":"快把火关了！","examplePinyin":"Kuài bǎ huǒ guān le!","exampleNumbered":"kuai4 ba3 huo3 guan1 le5","exampleTranslation":"Скорее выключи огонь!"},
          {"id":"tree","hanzi":"木","pinyin":"mù","numbered":"mu4","meanings":["дерево","древесина"],"distractors":["本","末","未","术"],"hint":"Ствол и ветви. У 本 есть дополнительная черта у корня.","example":"这张桌子是木头做的。","examplePinyin":"Zhè zhāng zhuōzi shì mùtou zuò de.","exampleNumbered":"zhe4 zhang1 zhuo1 zi5 shi4 mu4 tou5 zuo4 de5","exampleTranslation":"Этот стол сделан из дерева."},
          {"id":"person","hanzi":"人","pinyin":"rén","numbered":"ren2","meanings":["человек","люди"],"distractors":["入","八","大","个"],"hint":"人 и 入 похожи: обращайте внимание на соединение черт сверху.","example":"这里人很多。","examplePinyin":"Zhèlǐ rén hěn duō.","exampleNumbered":"zhe4 li3 ren2 hen3 duo1","exampleTranslation":"Здесь много людей."},
          {"id":"mouth","hanzi":"口","pinyin":"kǒu","numbered":"kou3","meanings":["рот"],"distractors":["日","回","田","目"],"hint":"Внутри 口 нет черт.","example":"请张开口。","examplePinyin":"Qǐng zhāngkāi kǒu.","exampleNumbered":"qing3 zhang1 kai1 kou3","exampleTranslation":"Пожалуйста, откройте рот."},
          {"id":"sun","hanzi":"日","pinyin":"rì","numbered":"ri4","meanings":["солнце","день"],"distractors":["目","曰","白","田"],"hint":"Одна горизонтальная черта внутри; у 目 их две.","example":"今天是几月几日？","examplePinyin":"Jīntiān shì jǐ yuè jǐ rì?","exampleNumbered":"jin1 tian1 shi4 ji3 yue4 ji3 ri4","exampleTranslation":"Какое сегодня число?"},
          {"id":"moon","hanzi":"月","pinyin":"yuè","numbered":"yue4","meanings":["луна","месяц"],"distractors":["目","用","日","且"],"hint":"月 означает и луну, и календарный месяц.","example":"你几月来？","examplePinyin":"Nǐ jǐ yuè lái?","exampleNumbered":"ni3 ji3 yue4 lai2","exampleTranslation":"В каком месяце ты приедешь?"},
          {"id":"mountain","hanzi":"山","pinyin":"shān","numbered":"shan1","meanings":["гора","горы"],"distractors":["出","仙","凶","屮"],"hint":"Три вершины, средняя выше остальных.","example":"周末去爬山吧。","examplePinyin":"Zhōumò qù pá shān ba.","exampleNumbered":"zhou1 mo4 qu4 pa2 shan1 ba5","exampleTranslation":"Давай на выходных сходим в горы."},
          {"id":"big","hanzi":"大","pinyin":"dà","numbered":"da4","meanings":["большой","крупный","большая","большое"],"distractors":["太","天","犬","夫"],"hint":"Человек с раскинутыми руками. У 太 есть точка.","example":"这件太大了。","examplePinyin":"Zhè jiàn tài dà le.","exampleNumbered":"zhe4 jian4 tai4 da4 le5","exampleTranslation":"Эта вещь слишком большая."},
          {"id":"small","hanzi":"小","pinyin":"xiǎo","numbered":"xiao3","meanings":["маленький","малый","небольшой","маленькая","маленькое"],"distractors":["少","水","木","尔"],"hint":"У 少 есть дополнительная наклонная черта снизу.","example":"有小一点的吗？","examplePinyin":"Yǒu xiǎo yìdiǎn de ma?","exampleNumbered":"you3 xiao3 yi4 dian3 de5 ma5","exampleTranslation":"Есть поменьше?"},
          {"id":"woman","hanzi":"女","pinyin":"nǚ","numbered":"nü3","meanings":["женщина","женский"],"distractors":["文","母","安","汝"],"hint":"При вводе можно писать nǚ, nü3, nv3 или nu:3.","example":"她是我们的女老师。","examplePinyin":"Tā shì wǒmen de nǚ lǎoshī.","exampleNumbered":"ta1 shi4 wo3 men5 de5 nü3 lao3 shi1","exampleTranslation":"Она наша учительница."},
          {"id":"child","hanzi":"子","pinyin":"zǐ","numbered":"zi3","meanings":["ребенок","дитя","сын"],"distractors":["孑","了","字","予"],"hint":"В 子 длинная горизонтальная черта пересекает середину.","example":"他们是父子。","examplePinyin":"Tāmen shì fùzǐ.","exampleNumbered":"ta1 men5 shi4 fu4 zi3","exampleTranslation":"Они отец и сын."},
          {"id":"good","hanzi":"好","pinyin":"hǎo","numbered":"hao3","meanings":["хороший","хорошо","хорошая","хорошее"],"distractors":["妈","她","如","妹"],"hint":"В этой карточке 好 читается hǎo: хороший. Справа — 子.","example":"这个办法很好。","examplePinyin":"Zhège bànfǎ hěn hǎo.","exampleNumbered":"zhe4 ge5 ban4 fa3 hen3 hao3","exampleTranslation":"Это очень хороший способ."},
          {"id":"china","hanzi":"中国","pinyin":"Zhōngguó","numbered":"zhong1 guo2","meanings":["китай"],"distractors":["中园","串国","忠国","申国"],"hint":"中 — середина; 国 — страна. Используем упрощённое 国 (традиционное 國).","example":"我在中国学中文。","examplePinyin":"Wǒ zài Zhōngguó xué Zhōngwén.","exampleNumbered":"wo3 zai4 zhong1 guo2 xue2 zhong1 wen2","exampleTranslation":"Я учу китайский в Китае."},
          {"id":"student","hanzi":"学生","pinyin":"xuésheng","numbered":"xue2 sheng5","meanings":["ученик","ученица","студент","студентка","учащийся"],"distractors":["学牛","字生","学王","宇生"],"hint":"В этом слове второй слог нейтральный: xuésheng. У 生 на одну черту больше, чем у 牛.","example":"你也是学生吗？","examplePinyin":"Nǐ yě shì xuésheng ma?","exampleNumbered":"ni3 ye3 shi4 xue2 sheng5 ma5","exampleTranslation":"Ты тоже учишься?"},
          {"id":"hello","hanzi":"你好","pinyin":"nǐ hǎo","numbered":"ni3 hao3","meanings":["привет","здравствуйте","здравствуй"],"distractors":["你妤","他好","你妈","妳好"],"alternatives":["妳好"],"hint":"Словарные тоны: 3 + 3. В связной речи первый третий тон обычно звучит как второй.","example":"你好，请问车站在哪儿？","examplePinyin":"Nǐ hǎo, qǐngwèn chēzhàn zài nǎr?","exampleNumbered":"ni3 hao3 qing3 wen4 che1 zhan4 zai4 nar3","exampleTranslation":"Здравствуйте, подскажите, где остановка?"}
        ]"""

    private val byId by lazy { StudyStore.decodeWords(json).associateBy(Word::id) }
    private val exampleReadings by lazy {
        val rows = JSONArray(json)
        (0 until rows.length()).associate { index ->
            val card = rows.getJSONObject(index)
            (card.getString("example") to card.getString("examplePinyin")) to card.getString("exampleNumbered")
        }
    }

    /** Restore examples on legacy starter cards, including cards with user-added synonyms. */
    fun withExample(word: Word): Word {
        if (word.example.isNotBlank()) return word
        val starter = byId[word.id] ?: return word
        if (word.hanzi != starter.hanzi || Answers.pronunciationKey(word) != Answers.pronunciationKey(starter)) return word
        val meanings = word.meanings.map(Answers::meaning).toSet()
        if (!starter.meanings.map(Answers::meaning).all(meanings::contains)) return word
        return word.copy(
            example = starter.example,
            examplePinyin = starter.examplePinyin,
            exampleTranslation = starter.exampleTranslation
        )
    }

    fun exampleReading(word: Word): String? = exampleReadings[word.example to word.examplePinyin]
}
