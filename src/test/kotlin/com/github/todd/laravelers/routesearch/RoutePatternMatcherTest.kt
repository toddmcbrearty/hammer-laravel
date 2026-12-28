package com.github.todd.laravelers.routesearch

import com.github.todd.laravelers.routesearch.matcher.RoutePatternMatcher
import com.github.todd.laravelers.routesearch.model.RouteItem
import com.intellij.testFramework.LightVirtualFile
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class RoutePatternMatcherTest {

    private val dummyFile = LightVirtualFile("web.php", "")

    private fun createItem(method: String, uri: String, name: String? = null, action: String? = null): RouteItem {
        return RouteItem(
            method = method,
            uri = uri,
            rawUri = uri,
            action = action,
            name = name,
            file = dummyFile,
            filePath = "routes/web.php",
            lineNumber = 10,
            lineContent = "Route::get('$uri', ...);"
        )
    }

    @Test
    fun `test matches empty parameter placeholder with variable`() {
        // Requirement: /go/to/{}/edit matches route with variable parameter like /go/to/{user}/edit
        val query = RoutePatternMatcher.parseQuery("/go/to/{}/edit")

        val match1 = createItem("GET", "/go/to/{user}/edit")
        val match2 = createItem("GET", "/go/to/{id}/edit")
        val match3 = createItem("GET", "/go/to/{post:slug}/edit")
        val match4 = createItem("GET", "/go/to/{id?}/edit")
        val matchWithoutSlash = createItem("GET", "go/to/{id}/edit")

        assertNotNull(RoutePatternMatcher.match(match1, query))
        assertNotNull(RoutePatternMatcher.match(match2, query))
        assertNotNull(RoutePatternMatcher.match(match3, query))
        assertNotNull(RoutePatternMatcher.match(match4, query))
        assertNotNull(RoutePatternMatcher.match(matchWithoutSlash, query))

        // Non matches
        val noMatch1 = createItem("GET", "/go/to/static/edit")
        val noMatch2 = createItem("GET", "/go/to/{id}/delete")
        val noMatch3 = createItem("GET", "/other/path")

        assertNull(RoutePatternMatcher.match(noMatch1, query))
        assertNull(RoutePatternMatcher.match(noMatch2, query))
        assertNull(RoutePatternMatcher.match(noMatch3, query))
    }

    @Test
    fun `test matches with multiple empty variable placeholders`() {
        val query = RoutePatternMatcher.parseQuery("/organizations/{}/teams/{}/members")

        val match = createItem("GET", "/organizations/{org}/teams/{team}/members")
        val matchUuid = createItem("GET", "/organizations/{organization:uuid}/teams/{team_id}/members")

        assertNotNull(RoutePatternMatcher.match(match, query))
        assertNotNull(RoutePatternMatcher.match(matchUuid, query))

        val nonMatch = createItem("GET", "/organizations/fixed/teams/{team}/members")
        assertNull(RoutePatternMatcher.match(nonMatch, query))
    }

    @Test
    fun `test matches named variable specifically`() {
        val query = RoutePatternMatcher.parseQuery("/users/{id}")

        val match1 = createItem("GET", "/users/{id}")
        val match2 = createItem("GET", "/users/{id?}")
        val match3 = createItem("GET", "/users/{userId}")

        assertNotNull(RoutePatternMatcher.match(match1, query))
        assertNotNull(RoutePatternMatcher.match(match2, query))
        assertNotNull(RoutePatternMatcher.match(match3, query))

        val differentParam = createItem("GET", "/users/{slug}")
        assertNull(RoutePatternMatcher.match(differentParam, query))
    }

    @Test
    fun `test method filtering in query`() {
        val query = RoutePatternMatcher.parseQuery("POST /go/to/{}/edit")

        val postItem = createItem("POST", "/go/to/{id}/edit")
        val getItem = createItem("GET", "/go/to/{id}/edit")

        assertNotNull(RoutePatternMatcher.match(postItem, query))
        assertNull(RoutePatternMatcher.match(getItem, query))
    }

    @Test
    fun `test search by route name and controller`() {
        val queryName = RoutePatternMatcher.parseQuery("users.edit")
        val itemWithName = createItem("GET", "/users/{id}/edit", name = "users.edit")
        assertNotNull(RoutePatternMatcher.match(itemWithName, queryName))

        val queryCtrl = RoutePatternMatcher.parseQuery("UserController")
        val itemWithCtrl = createItem("GET", "/users/{id}", action = "UserController@show")
        assertNotNull(RoutePatternMatcher.match(itemWithCtrl, queryCtrl))
    }

    @Test
    fun `test matchesUri helper function`() {
        assertTrue(RoutePatternMatcher.matchesUri("/go/to/{user}/edit", "/go/to/{}/edit"))
        assertTrue(RoutePatternMatcher.matchesUri("go/to/{id}/edit", "/go/to/{}/edit"))
        assertTrue(RoutePatternMatcher.matchesUri("/go/to/{user:slug}/edit", "go/to/{}/edit"))
        assertFalse(RoutePatternMatcher.matchesUri("/go/to/view", "/go/to/{}/edit"))
    }

    @Test
    fun `test matches concrete path with numeric id against parameter route`() {
        // Requirement: pasting admin/company/188/accounts finds admin/company/{}/accounts
        val query = RoutePatternMatcher.parseQuery("admin/company/188/accounts")

        val matchPlaceholder = createItem("GET", "admin/company/{}/accounts")
        val matchNamedParam = createItem("GET", "admin/company/{company}/accounts")
        val matchIdParam = createItem("GET", "/admin/company/{id}/accounts")
        val matchOptionalParam = createItem("GET", "admin/company/{company}/accounts/{tab?}")

        assertNotNull(RoutePatternMatcher.match(matchPlaceholder, query))
        assertNotNull(RoutePatternMatcher.match(matchNamedParam, query))
        assertNotNull(RoutePatternMatcher.match(matchIdParam, query))
        assertNotNull(RoutePatternMatcher.match(matchOptionalParam, query))

        // matchesUri helper check
        assertTrue(RoutePatternMatcher.matchesUri("admin/company/{}/accounts", "admin/company/188/accounts"))
        assertTrue(RoutePatternMatcher.matchesUri("/admin/company/{company}/accounts", "admin/company/188/accounts"))
        assertTrue(RoutePatternMatcher.matchesUriExact("admin/company/{}/accounts", "admin/company/188/accounts"))

        // Non-matches
        val differentPath = createItem("GET", "admin/company/{}/settings")
        val differentPrefix = createItem("GET", "admin/users/{}/accounts")
        assertNull(RoutePatternMatcher.match(differentPath, query))
        assertNull(RoutePatternMatcher.match(differentPrefix, query))
    }

    @Test
    fun `test matches concrete path from full url with domain and query params`() {
        val query = RoutePatternMatcher.parseQuery("https://app.test/admin/company/188/accounts?tab=billing#overview")
        val item = createItem("GET", "admin/company/{}/accounts")

        assertNotNull(RoutePatternMatcher.match(item, query))
    }

    @Test
    fun `test concrete path prefix and subpath matching`() {
        val fullRoute = createItem("GET", "/admin/company/{}/accounts")

        // Prefix match: admin/company/188
        val prefixQuery = RoutePatternMatcher.parseQuery("admin/company/188")
        assertNotNull(RoutePatternMatcher.match(fullRoute, prefixQuery))

        // Subpath match: company/188/accounts
        val subpathQuery = RoutePatternMatcher.parseQuery("company/188/accounts")
        assertNotNull(RoutePatternMatcher.match(fullRoute, subpathQuery))

        // Lone numeric ID without any literal route context should not match
        val loneNumberQuery = RoutePatternMatcher.parseQuery("188")
        assertNull(RoutePatternMatcher.match(fullRoute, loneNumberQuery))
    }

    @Test
    fun `test regex mode supports quantifiers question marks alternation and anchors`() {
        val query = RoutePatternMatcher.parseQuery("^/api/v\\d{1,2}/users?/(edit|update)$", regexMode = true)
        assertTrue(query.isRegexMode)
        assertNull(query.regexError)

        assertNotNull(RoutePatternMatcher.match(createItem("GET", "/api/v1/user/edit"), query))
        assertNotNull(RoutePatternMatcher.match(createItem("GET", "/api/v12/users/update"), query))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/api/v123/users/edit"), query))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/api/v1/users/delete"), query))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/prefix/api/v1/users/edit"), query))
    }

    @Test
    fun `test regex mode does not expand empty or named braces as route variables`() {
        // In regex mode, \{id\} matches literal {id} and {2} is a quantifier, not a parameter matcher
        val literalBraceQuery = RoutePatternMatcher.parseQuery("""^/users/\{id\}/edit$""", regexMode = true)
        assertNotNull(RoutePatternMatcher.match(createItem("GET", "/users/{id}/edit"), literalBraceQuery))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/users/{user}/edit"), literalBraceQuery))

        val quantifierQuery = RoutePatternMatcher.parseQuery("""^/items/[a-z]{2}$""", regexMode = true)
        assertNotNull(RoutePatternMatcher.match(createItem("GET", "/items/ab"), quantifierQuery))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/items/{ab}"), quantifierQuery))
    }

    @Test
    fun `test regex mode matches route name and controller action`() {
        val nameQuery = RoutePatternMatcher.parseQuery("""^admin\.(users|teams)\.(edit|update)$""", regexMode = true)
        assertNotNull(RoutePatternMatcher.match(createItem("GET", "/x", name = "admin.users.edit"), nameQuery))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/x", name = "admin.posts.edit"), nameQuery))

        val actionQuery = RoutePatternMatcher.parseQuery("""UserController@(store|update)""", regexMode = true)
        assertNotNull(RoutePatternMatcher.match(createItem("POST", "/x", action = "App\\Http\\Controllers\\UserController@update"), actionQuery))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/x", action = "UserController@index"), actionQuery))
    }

    @Test
    fun `test inline re prefix enables regex mode and supports method filter`() {
        val query = RoutePatternMatcher.parseQuery("""re:^/api/v\d+/orders?/\d{3}$""")
        assertTrue(query.isRegexMode)
        assertNull(query.regexError)
        assertNotNull(RoutePatternMatcher.match(createItem("GET", "/api/v2/order/123"), query))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/api/v2/order/12"), query))

        val postFirstQuery = RoutePatternMatcher.parseQuery("""POST re:^/users/\d+$""")
        assertNotNull(RoutePatternMatcher.match(createItem("POST", "/users/42"), postFirstQuery))
        assertNull(RoutePatternMatcher.match(createItem("GET", "/users/42"), postFirstQuery))

        val reFirstMethodQuery = RoutePatternMatcher.parseQuery("""RE:DELETE ^/users/\d+$""")
        assertNotNull(RoutePatternMatcher.match(createItem("DELETE", "/users/42"), reFirstMethodQuery))
        assertNull(RoutePatternMatcher.match(createItem("POST", "/users/42"), reFirstMethodQuery))
    }

    @Test
    fun `test invalid regex reports error and matches nothing`() {
        val invalid = RoutePatternMatcher.parseQuery("(unclosed", regexMode = true)
        assertTrue(invalid.isRegexMode)
        assertNotNull(invalid.regexError)
        assertNull(invalid.uriRegex)
        assertNull(RoutePatternMatcher.match(createItem("GET", "/(unclosed"), invalid))

        val invalidInline = RoutePatternMatcher.parseQuery("re:[abc")
        assertTrue(invalidInline.isRegexMode)
        assertNotNull(invalidInline.regexError)
        assertNull(RoutePatternMatcher.match(createItem("GET", "/abc"), invalidInline))
    }

    @Test
    fun `test matchesUri helpers with regex mode`() {
        assertTrue(RoutePatternMatcher.matchesUri("/api/v2/users", """/v\d+/users$""", regexMode = true))
        assertFalse(RoutePatternMatcher.matchesUriExact("/api/v2/users", """/v\d+/users$""", regexMode = true))
        assertTrue(RoutePatternMatcher.matchesUriExact("/api/v2/users", """^/api/v\d+/users$""", regexMode = true))
        assertTrue(RoutePatternMatcher.matchesUri("/users/99", """re:/users/\d+"""))
    }
}
