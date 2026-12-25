package tachiyomi.data

import app.cash.sqldelight.async.coroutines.await
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.util.Properties

class HiddenMangasTest {

    private lateinit var driver: JdbcSqliteDriver
    private lateinit var db: Database

    @BeforeEach
    fun setUp() = runBlocking<Unit> {
        driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        Database.Schema.create(driver).await()
        db = Database(
            driver = driver,
            historyAdapter = History.Adapter(last_readAdapter = DateColumnAdapter),
            mangasAdapter = Mangas.Adapter(
                genreAdapter = StringListColumnAdapter,
                update_strategyAdapter = UpdateStrategyColumnAdapter,
                memoAdapter = MemoColumnAdapter,
            ),
            chaptersAdapter = Chapters.Adapter(memoAdapter = MemoColumnAdapter),
        )
        listOf(VISIBLE, HIDDEN).forEach(::insertReadManga)
        db.hidden_mangasQueries.hide(listOf(HIDDEN))
    }

    @AfterEach
    fun tearDown() {
        driver.close()
    }

    @Test
    fun `manga escondido só aparece na biblioteca escondida`() = runBlocking<Unit> {
        db.libraryViewQueries.library().awaitAsList().map { it._id } shouldBe listOf(VISIBLE)
        db.libraryViewQueries.hiddenLibrary().awaitAsList().map { it._id } shouldBe listOf(HIDDEN)
    }

    @Test
    fun `manga escondido não aparece nos updates nem no histórico`() = runBlocking<Unit> {
        db.updatesViewQueries.getRecentUpdates(0, 100).awaitAsList().map { it.mangaId } shouldBe listOf(VISIBLE)
        db.updatesViewQueries.getUpdatesByReadStatus(true, 0, 100).awaitAsList().map { it.mangaId } shouldBe
            listOf(VISIBLE)
        db.historyViewQueries.history("").awaitAsList().map { it.mangaId } shouldBe listOf(VISIBLE)
        db.historyViewQueries.getLatestHistory().awaitAsList().map { it.mangaId } shouldBe listOf(VISIBLE)
        db.historyQueries.getReadDuration().awaitAsOne() shouldBe 60L
    }

    @Test
    fun `manga escondido não aparece na migração nem nos duplicados`() = runBlocking<Unit> {
        db.mangasQueries.getFavoriteBySourceId(1).awaitAsList().map { it._id } shouldBe listOf(VISIBLE)
        db.mangasQueries.getDuplicateLibraryManga(id = 99, title = "manga").awaitAsList().map { it._id } shouldBe
            listOf(VISIBLE)
    }

    @Test
    fun `progresso do manga escondido não vai para a cloud`() = runBlocking<Unit> {
        db.cloud_syncQueries.getFavoriteChaptersModifiedSince(0).awaitAsList().map { it.manga_id } shouldBe
            listOf(VISIBLE)
    }

    @Test
    fun `tirar da biblioteca deixa de esconder`() = runBlocking<Unit> {
        exec("UPDATE mangas SET favorite = 0 WHERE _id = $HIDDEN")

        db.hidden_mangasQueries.isHidden(HIDDEN).awaitAsOne() shouldBe false
    }

    @Test
    fun `mostrar devolve o manga à biblioteca com o estado que tinha`() = runBlocking<Unit> {
        db.hidden_mangasQueries.show(listOf(HIDDEN))

        val library = db.libraryViewQueries.library().awaitAsList()
        library.map { it._id } shouldBe listOf(VISIBLE, HIDDEN)
        library.last().reading_status shouldBe 4L
    }

    @Test
    fun `esconder marca o manga para enviar para a cloud`() = runBlocking<Unit> {
        exec("DELETE FROM cloud_dirty_mangas")

        db.hidden_mangasQueries.hide(listOf(HIDDEN))
        db.cloud_syncQueries.getFavoritesModifiedSince(0).awaitAsList() shouldBe emptyList()

        db.hidden_mangasQueries.hide(listOf(VISIBLE))
        db.cloud_syncQueries.getFavoritesModifiedSince(0).awaitAsList().map { it._id } shouldBe listOf(VISIBLE)
    }

    @Test
    fun `esconder um manga que já estava por enviar renova a marca`() = runBlocking<Unit> {
        exec("UPDATE cloud_dirty_mangas SET modified_at = 1")

        db.hidden_mangasQueries.hide(listOf(VISIBLE))

        db.cloud_syncQueries.getFavoritesModifiedSince(1000).awaitAsList().map { it._id } shouldBe listOf(VISIBLE)
    }

    @Test
    fun `a migração envia os que já estavam escondidos`() = runBlocking<Unit> {
        exec("DROP TRIGGER cloud_dirty_mangas_on_hide")
        exec("DELETE FROM cloud_dirty_mangas")

        Database.Schema.migrate(driver, 23, 24).await()

        db.cloud_syncQueries.getFavoritesModifiedSince(0).awaitAsList().map { it._id } shouldBe listOf(HIDDEN)
    }

    @Test
    fun `apagar um manga escondido da base de dados não falha`() = runBlocking<Unit> {
        exec("DELETE FROM mangas WHERE _id = $HIDDEN")

        db.hidden_mangasQueries.hiddenMangaIds().awaitAsList() shouldBe emptyList()
    }

    private fun insertReadManga(id: Long) {
        exec(
            "INSERT INTO mangas(_id, source, url, title, status, favorite, initialized, viewer, chapter_flags, " +
                "cover_last_modified, date_added, reading_status) " +
                "VALUES ($id, 1, '/$id', 'Manga $id', 1, 1, 1, 0, 0, 0, 1, 4)",
        )
        exec(
            "INSERT INTO chapters(_id, manga_id, url, name, read, bookmark, last_page_read, chapter_number, " +
                "source_order, date_fetch, date_upload) VALUES ($id, $id, '/c$id', 'C', 1, 0, 0, 1, 0, 10, 10)",
        )
        exec("INSERT INTO history(chapter_id, last_read, time_read) VALUES ($id, 5, 60)")
    }

    private fun exec(sql: String) {
        runBlocking { driver.execute(null, sql, 0).await() }
    }

    private companion object {
        const val VISIBLE = 1L
        const val HIDDEN = 2L
    }
}
