package com.example.myapplication.di;

import android.app.Application;
import android.os.SystemClock;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.lifecycle.ViewModel;
import androidx.lifecycle.ViewModelProvider;

import com.example.myapplication.BepNhaApplication;
import com.example.myapplication.presentation.catalog.CatalogHomeViewModel;
import com.example.myapplication.presentation.cooking.CookingSessionViewModel;
import com.example.myapplication.presentation.cookingjournal.CookingJournalViewModel;
import com.example.myapplication.presentation.discover.DiscoverSearchViewModel;
import com.example.myapplication.presentation.discover.DiscoverViewModel;
import com.example.myapplication.presentation.mealplan.MealPlanViewModel;
import com.example.myapplication.presentation.pantry.PantryViewModel;
import com.example.myapplication.presentation.personaldata.PersonalDataViewModel;
import com.example.myapplication.presentation.recipedetail.RecipeDetailViewModel;
import com.example.myapplication.presentation.shopping.ShoppingViewModel;

import java.util.UUID;

/** Supplies feature ViewModels with application-scoped repository contracts. */
public final class AppViewModelFactory implements ViewModelProvider.Factory {
    private final AppContainer appContainer;
    private final Application application;

    public AppViewModelFactory(BepNhaApplication application) {
        this.application = application;
        this.appContainer = application.getAppContainer();
    }

    @NonNull
    @Override
    @SuppressWarnings("unchecked")
    public <T extends ViewModel> T create(@NonNull Class<T> modelClass) {
        if (modelClass == PersonalDataViewModel.class) {
            return (T) new PersonalDataViewModel(appContainer.personalDataRepository,
                    appContainer.recipeCatalogRepository, appContainer.ioExecutor,
                    appContainer.catalogSync.replacements());
        }
        if (modelClass == MealPlanViewModel.class) {
            return (T) new MealPlanViewModel(appContainer.personalDataRepository,
                    appContainer.recipeCatalogRepository, appContainer.ioExecutor,
                    appContainer.catalogSync.replacements());
        }
        if (modelClass == ShoppingViewModel.class) {
            return (T) new ShoppingViewModel(appContainer.personalDataRepository,
                    appContainer.recipeCatalogRepository, appContainer.ioExecutor);
        }
        if (modelClass == PantryViewModel.class) {
            return (T) new PantryViewModel(appContainer.personalDataRepository, appContainer.ioExecutor);
        }
        if (modelClass == CookingJournalViewModel.class) {
            return (T) new CookingJournalViewModel(appContainer.personalDataRepository, appContainer.ioExecutor);
        }
        if (modelClass == DiscoverSearchViewModel.class) {
            return (T) new DiscoverSearchViewModel(appContainer.searchHistoryRepository, appContainer.ioExecutor);
        }
        if (modelClass == DiscoverViewModel.class) {
            return (T) new DiscoverViewModel();
        }
        if (modelClass == CatalogHomeViewModel.class) {
            return (T) new CatalogHomeViewModel(appContainer.recipeCatalogRepository, appContainer.catalogSync,
                    appContainer.catalogConnectivity, appContainer.ioExecutor, ContextCompat.getMainExecutor(application));
        }
        if (modelClass == RecipeDetailViewModel.class) {
            return (T) new RecipeDetailViewModel(appContainer.recipeCatalogRepository,
                    appContainer.catalogSync::ensureSnapshot, appContainer.catalogSync::refresh, appContainer.ioExecutor,
                    ContextCompat.getMainExecutor(application), appContainer.catalogSync.replacements());
        }
        if (modelClass == CookingSessionViewModel.class) {
            return (T) new CookingSessionViewModel(appContainer.recipeCatalogRepository, appContainer.ioExecutor,
                    ContextCompat.getMainExecutor(application), System::currentTimeMillis,
                    () -> UUID.randomUUID().toString(), SystemClock::elapsedRealtime,
                    appContainer.cookingSessionStore, () -> {
                        try {
                            int boot = android.provider.Settings.Global.getInt(application.getContentResolver(),
                                    android.provider.Settings.Global.BOOT_COUNT, -1);
                            return boot < 0 ? null : Integer.toString(boot);
                        } catch (SecurityException unavailable) {
                            return null;
                        }
                    });
        }
        throw new IllegalArgumentException("Unknown ViewModel class: " + modelClass.getName());
    }
}
