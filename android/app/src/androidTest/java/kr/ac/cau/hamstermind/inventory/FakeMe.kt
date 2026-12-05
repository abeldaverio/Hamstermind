package kr.ac.cau.hamstermind.inventory

import kr.ac.cau.hamstermind.net.dto.ByRarityDto
import kr.ac.cau.hamstermind.net.dto.CompletionDto
import kr.ac.cau.hamstermind.net.dto.MeDto
import kr.ac.cau.hamstermind.net.dto.RarityProgressDto

/** A `GET /me` answer for the tests. Mirrors the one in src/test: the two
 * source sets cannot share a fixture without a module in between. */
internal fun fakeMe(
    owned: Int = 0,
    total: Int = 280,
    percent: Double = 0.0,
    common: Pair<Int, Int> = 0 to 145,
    rare: Pair<Int, Int> = 0 to 86,
    ultraRare: Pair<Int, Int> = 0 to 39,
    legendary: Pair<Int, Int> = 0 to 10,
) = MeDto(
    id = "u-1",
    pseudo = "leo-dev",
    email = "leo-dev@example.com",
    packCredit = 10,
    nextPackInSeconds = 0,
    showcaseTitle = null,
    completion = CompletionDto(
        owned = owned,
        total = total,
        percent = percent,
        byRarity = ByRarityDto(
            common = RarityProgressDto(common.first, common.second),
            rare = RarityProgressDto(rare.first, rare.second),
            ultraRare = RarityProgressDto(ultraRare.first, ultraRare.second),
            legendary = RarityProgressDto(legendary.first, legendary.second),
        ),
    ),
)
