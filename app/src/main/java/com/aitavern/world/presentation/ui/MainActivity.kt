package com.aitavern.world.presentation.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.aitavern.world.data.repository.TierHighlightRepository
import com.aitavern.world.presentation.navigation.AppNavigation
import com.aitavern.world.presentation.ui.common.StarDreamTheme
import com.aitavern.world.presentation.ui.common.TierHighlightHost
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var tierHighlights: TierHighlightRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            StarDreamTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    val navController = rememberNavController()
                    TierHighlightHost(tierHighlights) { AppNavigation(navController = navController) }
                }
            }
        }
    }
}
