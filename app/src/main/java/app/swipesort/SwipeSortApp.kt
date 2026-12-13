package app.swipesort

import android.app.Application
import app.swipesort.data.MediaRepository
import app.swipesort.data.RoomDecisionStore
import app.swipesort.data.SettingsRepository
import app.swipesort.data.db.AppDatabase
import app.swipesort.domain.DecisionEngine

class SwipeSortApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual dependency container: one instance of each repository for the whole process. */
class AppContainer(app: Application) {
    val media = MediaRepository(app)
    val settings = SettingsRepository(app)
    private val db = AppDatabase.create(app)
    val store = RoomDecisionStore(db.decisions())
    val engine = DecisionEngine(store)
}
