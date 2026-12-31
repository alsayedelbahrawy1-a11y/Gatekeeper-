package com.alsayed.gatekeeper

/** شكل كوكبة: نجوم بمواضع نسبية (0..1) وخطوط بينها. */
data class ConstellationDef(
    val id: String,
    val name: String,
    val price: Int,
    val levelGate: Int,
    val stars: List<Pair<Float, Float>>,
    val lines: List<Pair<Int, Int>>
) {
    val starCount: Int get() = stars.size
}

/**
 * الاثنا عشر كوكبة: بيانات فقط، والرسم هندسة في SkyView.
 * المواضع نسبية داخل مربع الكوكبة، والنجوم مرتبة بترتيب امتلائها جلسة ورا جلسة.
 */
object Constellations {

    private fun c(id: String, name: String, price: Int, gate: Int, stars: List<Pair<Float, Float>>, lines: List<Pair<Int, Int>>) =
        ConstellationDef(id, name, price, gate, stars, lines)

    /** الدب الأكبر: سبعة نجوم، المغرفة كلها. */
    val URSA_MAJOR = c(
        "ursa_major", "Ursa Major", 120, 1,
        listOf(
            0.10f to 0.46f, // Dubhe
            0.24f to 0.36f, // Merak
            0.38f to 0.42f, // Phecda
            0.50f to 0.48f, // Megrez
            0.62f to 0.38f, // Alioth
            0.76f to 0.30f, // Mizar
            0.90f to 0.34f  // Alkaid
        ),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 0, 3 to 4, 4 to 5, 5 to 6)
    )

    /** ذات الكرسي: خمسة نجوم على شكل W. */
    val CASSIOPEIA = c(
        "cassiopeia", "Cassiopeia", 160, 2,
        listOf(
            0.08f to 0.74f,
            0.30f to 0.30f,
            0.50f to 0.62f,
            0.70f to 0.26f,
            0.92f to 0.70f
        ),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4)
    )

    /** الجبار: كتفان، حزام من ثلاث، وقدمان. */
    val ORION = c(
        "orion", "Orion", 220, 3,
        listOf(
            0.50f to 0.04f, // Meissa, the head
            0.26f to 0.26f, // Betelgeuse
            0.72f to 0.28f, // Bellatrix
            0.38f to 0.50f, // Alnitak
            0.50f to 0.50f, // Alnilam
            0.62f to 0.50f, // Mintaka
            0.28f to 0.90f, // Saiph
            0.74f to 0.86f  // Rigel
        ),
        listOf(0 to 1, 0 to 2, 1 to 3, 2 to 5, 3 to 4, 4 to 5, 3 to 6, 5 to 7)
    )

    /** الدجاجة: الصليب الشمالي. */
    val CYGNUS = c(
        "cygnus", "Cygnus", 280, 4,
        listOf(
            0.50f to 0.06f, // Deneb
            0.50f to 0.44f, // Sadr
            0.22f to 0.54f, // Gienah
            0.78f to 0.54f, // Delta
            0.50f to 0.92f  // Albireo
        ),
        listOf(0 to 1, 1 to 2, 1 to 3, 1 to 4)
    )

    /** القيثارة: النسر الواقع وقاعدة على شكل طائرة ورقية. */
    val LYRA = c(
        "lyra", "Lyra", 340, 5,
        listOf(
            0.50f to 0.06f, // Vega
            0.28f to 0.40f, // Sheliak
            0.58f to 0.38f, // Sulafat
            0.34f to 0.74f, // Zeta
            0.58f to 0.82f, // Epsilon
            0.74f to 0.58f  // Delta
        ),
        listOf(0 to 1, 0 to 2, 1 to 3, 3 to 4, 4 to 2, 2 to 5)
    )

    /** الثور: وجه على شكل V وقرنان. */
    val TAURUS = c(
        "taurus", "Taurus", 400, 6,
        listOf(
            0.44f to 0.56f, // Aldebaran
            0.26f to 0.44f,
            0.34f to 0.66f,
            0.56f to 0.64f,
            0.60f to 0.42f,
            0.74f to 0.10f, // Elnath, horn
            0.86f to 0.24f  // Zeta, horn
        ),
        listOf(1 to 0, 0 to 3, 3 to 4, 4 to 0, 2 to 0, 4 to 5, 5 to 6)
    )

    /** التوأمان: رأســان وجسمان متوازيان. */
    val GEMINI = c(
        "gemini", "Gemini", 460, 7,
        listOf(
            0.34f to 0.08f, // Castor
            0.60f to 0.14f, // Pollux
            0.30f to 0.34f,
            0.56f to 0.38f,
            0.24f to 0.60f,
            0.50f to 0.62f,
            0.20f to 0.90f,
            0.46f to 0.88f
        ),
        listOf(0 to 1, 0 to 2, 2 to 4, 4 to 6, 1 to 3, 3 to 5, 5 to 7, 2 to 3, 4 to 5)
    )

    /** الأسد: المنجل والجسم. */
    val LEO = c(
        "leo", "Leo", 520, 8,
        listOf(
            0.24f to 0.82f, // Regulus
            0.20f to 0.60f,
            0.30f to 0.42f,
            0.42f to 0.30f,
            0.56f to 0.36f,
            0.66f to 0.54f, // Zosma
            0.60f to 0.70f, // Chertan
            0.88f to 0.62f  // Denebola
        ),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 7, 7 to 6, 6 to 0, 5 to 6)
    )

    /** العقرب: رأس قصير وذيل طويل بينحني لفوق. */
    val SCORPIUS = c(
        "scorpius", "Scorpius", 600, 9,
        listOf(
            0.12f to 0.36f,
            0.20f to 0.24f,
            0.28f to 0.30f,
            0.40f to 0.34f, // Antares
            0.52f to 0.48f,
            0.60f to 0.62f,
            0.70f to 0.74f,
            0.82f to 0.78f,
            0.90f to 0.64f,
            0.84f to 0.48f  // Shaula, the stinger
        ),
        listOf(0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6, 6 to 7, 7 to 8, 8 to 9)
    )

    /** النسر: الطائر بجناحين مفرودين. */
    val AQUILA = c(
        "aquila", "Aquila", 660, 10,
        listOf(
            0.50f to 0.46f, // Altair
            0.44f to 0.28f, // Tarazed
            0.58f to 0.60f, // Alshain
            0.24f to 0.36f,
            0.14f to 0.54f,
            0.78f to 0.34f,
            0.88f to 0.52f
        ),
        listOf(1 to 0, 0 to 2, 0 to 3, 3 to 4, 0 to 5, 5 to 6)
    )

    /** حامل رأس الغول: شكل Y. */
    val PERSEUS = c(
        "perseus", "Perseus", 720, 11,
        listOf(
            0.42f to 0.22f, // Mirfak
            0.48f to 0.52f, // Algol
            0.24f to 0.40f,
            0.62f to 0.36f,
            0.36f to 0.78f,
            0.58f to 0.72f
        ),
        listOf(0 to 2, 0 to 3, 0 to 1, 1 to 4, 1 to 5)
    )

    /** المرأة المسلسلة: سلسلة طويلة من أربعة نجوم وفرع صغير. */
    val ANDROMEDA = c(
        "andromeda", "Andromeda", 800, 12,
        listOf(
            0.10f to 0.34f, // Alpheratz
            0.32f to 0.42f,
            0.52f to 0.52f, // Mirach
            0.74f to 0.40f, // Almach
            0.64f to 0.72f
        ),
        listOf(0 to 1, 1 to 2, 2 to 3, 2 to 4)
    )

    val ALL: List<ConstellationDef> = listOf(
        URSA_MAJOR, CASSIOPEIA, ORION, CYGNUS, LYRA, TAURUS,
        GEMINI, LEO, SCORPIUS, AQUILA, PERSEUS, ANDROMEDA
    )

    fun byId(id: String): ConstellationDef? = ALL.firstOrNull { it.id == id }
}
