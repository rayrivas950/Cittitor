package com.example.cittitor2

import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.room.Room
import com.example.cittitor2.data.db.AppDatabase
import com.example.cittitor2.data.extractor.EpubExtractorImpl
import com.example.cittitor2.data.repository.BookRepository
import com.example.cittitor2.presentation.library.LibraryScreen
import com.example.cittitor2.presentation.library.LibraryViewModel
import com.example.cittitor2.ui.theme.Cittitor2Theme
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.NavType
import androidx.navigation.navArgument
import com.example.cittitor2.presentation.reader.ReaderScreen
import com.example.cittitor2.presentation.reader.ReaderViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        
        val db = Room.databaseBuilder(
            applicationContext,
            AppDatabase::class.java, "cittitor-db"
        ).fallbackToDestructiveMigration()
         .build()
        val bookRepository = BookRepository(
            db.bookDao(), 
            db.paragraphDao(), 
            db.chapterDao(),
            db.pageMapDao(),
            db.characterDao()
        )

        setContent {
            Cittitor2Theme {
                val navController = rememberNavController()
                
                NavHost(navController = navController, startDestination = "library") {
                    composable("library") {
                        val factory = object : ViewModelProvider.Factory {
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return LibraryViewModel(
                                    EpubExtractorImpl(), 
                                    bookRepository
                                ) as T
                            }
                        }
                        val viewModel: LibraryViewModel = viewModel(factory = factory)
                        val isLoading = viewModel.isLoading.collectAsState()
                        val booksList = viewModel.books.collectAsState()

                        LibraryScreen(
                            isLoading = isLoading.value,
                            books = booksList.value,
                            onEpubImported = { uri ->
                                Toast.makeText(this@MainActivity, "Importando recurso...", Toast.LENGTH_SHORT).show()
                                viewModel.importBook(this@MainActivity, uri)
                            },
                            onDeleteBook = { id ->
                                viewModel.deleteBook(id)
                                Toast.makeText(this@MainActivity, "Libro eliminado.", Toast.LENGTH_SHORT).show()
                            },
                            onBookClick = { bookId ->
                                navController.navigate("reader/$bookId")
                            },
                            onDebugClick = {
                                navController.navigate("voice_debug")
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    
                    composable(
                        route = "reader/{bookId}",
                        arguments = listOf(navArgument("bookId") { type = NavType.LongType })
                    ) { backStackEntry ->
                        val bookId = backStackEntry.arguments?.getLong("bookId") ?: return@composable
                        
                        val readerFactory = object : ViewModelProvider.Factory {
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return ReaderViewModel(bookId, bookRepository, applicationContext) as T
                            }
                        }
                        val readerViewModel: ReaderViewModel = viewModel(factory = readerFactory)
                        
                        ReaderScreen(
                            viewModel = readerViewModel,
                            onBack = { navController.popBackStack() }
                        )
                    }

                    composable("voice_debug") {
                        val debugFactory = object : ViewModelProvider.Factory {
                            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                return com.example.cittitor2.presentation.debug.VoiceDebugViewModel(applicationContext) as T
                            }
                        }
                        val debugViewModel: com.example.cittitor2.presentation.debug.VoiceDebugViewModel = 
                            viewModel(factory = debugFactory)
                        
                        com.example.cittitor2.presentation.debug.VoiceDebugScreen(viewModel = debugViewModel)
                    }
                }
            }
        }
    }
}