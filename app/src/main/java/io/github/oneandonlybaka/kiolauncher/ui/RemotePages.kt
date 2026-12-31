// SPDX-License-Identifier: GPL-3.0-or-later
package io.github.oneandonlybaka.kiolauncher.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.oneandonlybaka.kiolauncher.data.DashboardUrl
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowCommand
import io.github.oneandonlybaka.kiolauncher.mqtt.ShowPage
import io.github.oneandonlybaka.kiolauncher.mqtt.ShownInside
import io.github.oneandonlybaka.kiolauncher.ui.dashboard.DashboardController
import io.github.oneandonlybaka.kiolauncher.ui.home.HomeViewModel
import io.github.oneandonlybaka.kiolauncher.ui.home.Screen

/** Puts the pages Home Assistant asks for in front, and brings back what was there before. */
class RemotePages(private val vm: HomeViewModel, private val dashboard: DashboardController) {
    /** Home Assistant asked for the dashboard while the pattern lock is on: shown on the rest screen, read-only. */
    var lockedView by mutableStateOf<String?>(null)
        private set

    private var shownBefore: Shown? = null

    /**
     * [resting] and [locked] are the panel's state at the moment the request is carried out,
     * [pageHeld] whether the dashboard stayed in sight when it locked.
     */
    fun handle(request: ShowCommand, dashboardUrl: String, resting: Boolean, locked: Boolean, pageHeld: Boolean) {
        if (request.page == ShowPage.Back) {
            goBack(locked)
            return
        }
        // Kept across several requests in a row; taken anew once somebody has used, locked or unlocked the panel in between.
        val before = shownBefore?.takeIf { vm.lock.lastTouchElapsed <= it.at && it.locked == locked }
            ?: Shown(resting, locked, lockedView ?: openView().takeIf { pageHeld }, vm.currentPage, openView(), 0)
        putInFront(request.page, ShowCommand.url(dashboardUrl, request.path), locked)
        // Stamped last: showing the page counts as a touch itself.
        vm.touched()
        shownBefore = before.copy(at = vm.lock.lastTouchElapsed)
    }

    /** Where the dashboard is, also after somebody has moved on inside it; never a page of the sign-in. */
    private fun openView(): String =
        dashboard.shownAddress.takeIf { ShownInside.view(it, dashboard.url).isNotEmpty() }?.let { DashboardUrl.withLoginOf(dashboard.url, it) } ?: dashboard.url

    /**
     * Whether the locked panel may go on showing the dashboard page it was left on: it was open in
     * the launcher, it is there, and it is not Home Assistant's sign-in.
     */
    fun canHold(): Boolean = lockedView == null && vm.screen == Screen.Home && vm.currentPage == ShowPage.Dashboard &&
        dashboard.error == null && ShownInside.view(dashboard.shownAddress, dashboard.url).isNotEmpty()

    /** To the start page, and there to the dashboard as it is set up. */
    fun startPage(dashboardUrl: String) {
        vm.goHome()
        dashboard.show(dashboardUrl)
    }

    /** Unlocked with the pattern: what was only to look at is now there to use. */
    fun unlocked() {
        val view = lockedView ?: return
        lockedView = null
        vm.show(Screen.Home)
        dashboard.show(view)
        vm.pageRequest = ShowPage.Dashboard
    }

    fun dropLockedView() {
        lockedView = null
    }

    /** Back to what was there before Home Assistant put something in front. */
    private fun goBack(locked: Boolean) {
        val last = shownBefore ?: return
        shownBefore = null
        when {
            // The lock is never opened from here: at most the clock comes back.
            locked -> lockedView = if (last.locked) last.lockedView else null
            else -> {
                // What was there may have come without encryption and no longer be allowed: then the page stays as it is.
                if (dashboard.allows(last.url)) dashboard.show(last.url)
                vm.show(Screen.Home)
                vm.pageRequest = last.page
                if (last.resting) vm.lock.rest() else vm.lock.wake()
            }
        }
    }

    private fun putInFront(page: ShowPage, url: String, locked: Boolean) {
        when {
            page == ShowPage.Clock -> {
                lockedView = null
                vm.lock.rest()
            }
            locked -> if (page == ShowPage.Dashboard) lockedView = url
            else -> {
                vm.lock.wake()
                vm.show(Screen.Home)
                if (page == ShowPage.Dashboard) dashboard.show(url)
                vm.pageRequest = page
            }
        }
    }

    /** What the panel showed before Home Assistant put a page in front. */
    private data class Shown(
        val resting: Boolean,
        val locked: Boolean,
        val lockedView: String?,
        val page: ShowPage,
        val url: String,
        val at: Long,
    )
}
