package ua.monosync.core.ai

/** A model file for the phone. [chip] is the only processor it runs on, null for the one that runs anywhere. */
class PhoneModelFile(
    val id: String,
    private val repo: String,
    private val commit: String,
    val file: String,
    val size: Long,
    val sha256: String,
    /** Physical memory of the phone, in bytes. */
    val memory: Long,
    val chip: String? = null,
    val context: Int = 4096,
    val photos: Boolean = true,
    /** Nobody has proved it on this chip well enough to offer it first. */
    val trial: Boolean = false,
) {
    val url get() = "https://huggingface.co/$repo/resolve/$commit/$file"
    val npu get() = chip != null
}

object PhoneModels {
    private const val GB = 1_000_000_000L
    private const val E2B = "litert-community/gemma-4-E2B-it-litert-lm"
    private const val E4B = "litert-community/Gemma4-E4B-IT-Tensor-NPU"
    private const val NOW = "c6a1202a829ddd234650c1adaebfa7215c935c8b"
    private const val ELITE = "c9190371a5b7a1129af8da87e10b60e1ff9c8967"
    private const val TENSOR = "c042912c1487ca92720fffbad41d3c805ce013f4"
    private const val SHADOW = "assassinshadow/Gemma-4-E2B-it-text-SM8450-LiteRT-LM-NPU"
    private const val SHADOW_AT = "5626bbc7e15325b2ec5938ecf4a54e49c3f84424"

    val ANY = PhoneModelFile("gemma-4-e2b", E2B, NOW, "gemma-4-E2B-it.litertlm", 2_481_831_936, "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415", 5 * GB)

    val ALL = listOf(
        ANY,
        PhoneModelFile("gemma-4-e2b-g6", E2B, NOW, "gemma-4-E2B-it_Google_Tensor_G6.litertlm", 3_453_960_202, "d6cbe8d625f4965a8c32565f65ae774d19598d0d967a4c2101a7e04988daaf58", 7 * GB, "tensor g6"),
        PhoneModelFile("gemma-4-e2b-g5", E2B, NOW, "gemma-4-E2B-it_Google_Tensor_G5.litertlm", 3_206_299_658, "72d056066f34362adcecf6b76995de67ad899f6f33dfe9079593c1acd2984191", 7 * GB, "tensor g5"),
        PhoneModelFile("gemma-4-e4b-g4", E4B, TENSOR, "Gemma4-E4B-IT_Tensor_G4.litertlm", 3_820_415_604, "9ae6f4ebc9b3dc27a0c4c46108b1b6ea0dc3b8d291a9d85f47aa7cb0850e8a41", 11 * GB, "tensor g4"),
        PhoneModelFile("gemma-4-e4b-g3", E4B, TENSOR, "Gemma4-E4B-IT_Tensor_G3.litertlm", 3_820_415_604, "e594b42a8a71438b7e0f1b6a68a98b2d291e4c11c09736702c9ce0b95ac2944d", 7 * GB, "tensor g3", photos = false, trial = true),
        PhoneModelFile("gemma-4-e2b-sm8850", E2B, ELITE, "gemma-4-E2B-it_qualcomm_sm8850.litertlm", 2_732_199_029, "e3f3b03f1dca897134ad8f3d8c3e1ca24fabc98956fefd0a9908ca1dd695e72a", 7 * GB, "sm8850", trial = true),
        PhoneModelFile("gemma-4-e2b-sm8750", E2B, ELITE, "gemma-4-E2B-it_qualcomm_sm8750.litertlm", 2_724_793_461, "248e732911222c173d6c7d7086258990fc009f23a6144fb8abcf43dd111c7a1b", 7 * GB, "sm8750", trial = true),
        PhoneModelFile("gemma-4-e2b-sm8450", SHADOW, SHADOW_AT, "gemma4-e2b-qat_sm8450.litertlm", 2_968_435_216, "0947bf296e110f905037c7192d0c03ffa4fbf7bf7c26eb8f9e4a828ac9a43413", 7 * GB, "sm8450", photos = false, trial = true),
        PhoneModelFile("gemma-4-e2b-sm8350", SHADOW, SHADOW_AT, "gemma4-e2b-qat-ctx32768-c22-mtp-multimodal_sm8350.litertlm", 3_463_518_836, "4680ca9b4fee11f4712d4806c0e30cf378a21dd417a115c01ebc2263e6874db6", 7 * GB, "sm8350", trial = true),
    )

    /** A tiny model that only checks that everything works; never offered to people. */
    val TINY = PhoneModelFile("qwen3-0.6b", "litert-community/Qwen3-0.6B", "8d42ab5f1db14cad987fac57aeb17d070f9e180d", "Qwen3-0.6B_dynamic_wi4b32_afp32.litertlm", 343_490_560, "bf1aba9ce8d963124407353c6aa4cbf72eba78db21ae133de983eac672ce83e0", GB, context = 2048, photos = false)
    val FILES = ALL + TINY

    fun byId(id: String) = FILES.firstOrNull { it.id == id }

    /** What this phone can run, the best first. Empty when it is too weak. */
    fun forPhone(soc: String, memory: Long, arm64: Boolean = true): List<PhoneModelFile> {
        if (!arm64) return emptyList()
        val chip = soc.trim().lowercase().removePrefix("google ")
        return ALL.filter { m -> memory >= m.memory && (m.chip == null || chip == m.chip || chip.startsWith(m.chip + "-")) }.sortedBy { if (it.trial) 2 else if (it.npu) 0 else 1 }
    }
}
