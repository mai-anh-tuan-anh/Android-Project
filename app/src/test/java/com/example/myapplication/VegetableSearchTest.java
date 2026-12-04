package com.example.myapplication;

import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.repository.SearchHistoryRepository;
import com.example.myapplication.presentation.discover.DiscoverSearchViewModel;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class VegetableSearchTest {
    private final DiscoverSearchViewModel viewModel = new DiscoverSearchViewModel(
            new SearchHistoryRepository() {
                @Override public String readSerializedSearchHistory() { return ""; }
                @Override public void writeSerializedSearchHistory(String value) {}
            }, task -> {});

    private final Recipe fishSoup = new Recipe("recipe-0001", "Canh chua cá", "", "30 phút", "Dễ",
            30, "Không giới hạn", Collections.singletonList("Món canh"),
            Arrays.asList("Cá", "Cà chua", "Rau thơm"));
    private final Recipe vegetableDish = new Recipe("vegetable", "Đậu bắp luộc", "", "10 phút", "Dễ",
            10, "Món chay", Collections.singletonList("Món rau"), Collections.singletonList("Đậu bắp"));
    private final Recipe vegetableSoup = new Recipe("vegetable-soup", "Canh rau ngót", "", "20 phút", "Dễ",
            20, "Không giới hạn", Collections.singletonList("Món canh"), Collections.singletonList("Rau ngót"));
    private final List<Recipe> recipes = Arrays.asList(fishSoup, vegetableDish, vegetableSoup);

    @Test
    public void rauMatchesDishNamesAndCategoryWithoutMatchingGarnishes() {
        viewModel.setSearchQuery(" Rau ");
        assertEquals(Arrays.asList(vegetableDish, vegetableSoup), viewModel.filterRecipes(recipes));
        viewModel.setSearchQuery("món rau");
        assertEquals(Collections.singletonList(vegetableDish), viewModel.filterRecipes(recipes));
    }

    @Test
    public void specificIngredientStillMatchesWithoutDiacritics() {
        viewModel.setSearchQuery("rau thom");
        assertEquals(Collections.singletonList(fishSoup), viewModel.filterRecipes(recipes));
    }
}
