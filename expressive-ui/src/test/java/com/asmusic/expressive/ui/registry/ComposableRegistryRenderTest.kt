package com.asmusic.expressive.ui.registry

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.port.FakeMusicState
import com.asmusic.expressive.ui.port.fakePorts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w411dp-h891dp-560dpi")
class ComposableRegistryRenderTest {
    @get:Rule
    val rule = createComposeRule()

    private val controller = AppController(fakePorts(FakeMusicState()), CoroutineScope(Dispatchers.Unconfined))
    private val state = controller.state.value

    @Test
    fun destinationRegistryRendersRegisteredRouteWithoutCentralWhen() {
        val registry = DestinationRegistry()
        registry.register<AppRoute.Settings> { _, _, _ -> Text("已注册的假目的地") }
        assertTrue(registry.supports(AppRoute.Settings))
        assertFalse(registry.supports(AppRoute.Search))

        rule.setContent {
            val handled = registry.Render(AppRoute.Settings, controller, state)
            if (!handled) Text("未注册路由")
        }
        rule.onNodeWithText("已注册的假目的地").assertIsDisplayed()
    }

    @Test
    fun destinationRegistryReportsUnhandledRoute() {
        val registry = DestinationRegistry()
        var handled = true
        rule.setContent {
            handled = registry.Render(AppRoute.Search, controller, state)
            Text(if (handled) "已处理" else "未注册路由")
        }
        rule.onNodeWithText("未注册路由").assertIsDisplayed()
        assertFalse(handled)
    }

    @Test
    fun librarySectionRegistryRendersRegisteredSectionContentInsideSharedList() {
        val registry = LibrarySectionRegistry()
        registry.register(LibrarySectionSpec(id = "downloads", label = "下载", order = 3)) {
            item(key = "downloads-item") { Text("下载分区内容") }
        }
        registry.register(LibrarySectionSpec(id = "playlists", label = "歌单", order = 0)) {
            item(key = "playlists-item") { Text("歌单分区内容") }
        }
        assertEquals(listOf("playlists", "downloads"), registry.specs().map { it.id })

        val sectionScope =
            LibrarySectionScope(
                controller = controller,
                state = state,
                data = LibrarySectionData(),
                columns = 2,
                registries = ExpressiveRegistries(),
            )
        rule.setContent {
            LazyColumn {
                val content = registry.contentFor("downloads")
                if (content != null) content(sectionScope) else item(key = "missing") { Text("缺少分区") }
            }
        }
        rule.onNodeWithText("下载分区内容").assertIsDisplayed()
    }

    @Test
    fun librarySectionRegistryReportsMissingSection() {
        val registry = LibrarySectionRegistry()
        val sectionScope =
            LibrarySectionScope(
                controller = controller,
                state = state,
                data = LibrarySectionData(),
                columns = 2,
                registries = ExpressiveRegistries(),
            )
        rule.setContent {
            LazyColumn {
                val content = registry.contentFor("missing")
                if (content != null) content(sectionScope) else item(key = "missing") { Text("缺少分区") }
            }
        }
        rule.onNodeWithText("缺少分区").assertIsDisplayed()
    }
}
