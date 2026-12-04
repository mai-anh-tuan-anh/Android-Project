package com.example.myapplication;

import com.example.myapplication.domain.model.Recipe;
import com.example.myapplication.domain.repository.SearchHistoryRepository;
import com.example.myapplication.presentation.discover.DiscoverSearchViewModel;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class DiscoverRecipeSearchTest {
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

    @Test
    public void shortTermsOnlyMatchWholeWordsAndKeepExplicitAccents() {
        Recipe cauliflower = dish("Bông cải xào tỏi", "Món rau", "Bông cải");
        Recipe beef = dish("Bún bò", "Bún/Phở", "Thịt bò");
        Recipe eggplant = dish("Cà tím nướng", "Món rau", "Cà tím");
        Recipe rice = dish("Cơm trắng", "Món khác", "Gạo");
        Recipe chicken = dish("Gà luộc", "Món hấp/luộc", "Thịt gà");
        List<Recipe> dishes = Arrays.asList(cauliflower, beef, eggplant, rice, chicken, fishSoup);
        viewModel.setSearchQuery("bo");
        assertEquals(Collections.singletonList(beef), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("ga");
        assertEquals(Collections.singletonList(chicken), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("cá");
        assertEquals(Collections.singletonList(fishSoup), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("ca tim");
        assertEquals(Collections.singletonList(eggplant), viewModel.filterRecipes(dishes));
    }

    @Test
    public void dishGroupsDoNotMatchIngredientsOrOtherMembersOfCombinedCategories() {
        Recipe bun = dish("Bún bò", "Bún/Phở", "Bún", "Bò");
        Recipe pho = dish("Phở gà", "Bún/Phở", "Bánh phở", "Thịt gà");
        Recipe fried = dish("Gà chiên", "Món chiên", "Thịt gà", "Bột chiên giòn");
        Recipe grilled = dish("Đậu hũ nướng", "Món nướng", "Đậu hũ", "Bột chiên giòn");
        Recipe braised = dish("Thịt kho trứng", "Món kho", "Thịt lợn", "Trứng");
        Recipe dryShrimp = dish("Canh bí nấu tôm khô", "Món canh", "Tôm khô");
        List<Recipe> dishes = Arrays.asList(bun, pho, fried, grilled, braised, dryShrimp);
        viewModel.setSearchQuery("phở");
        assertEquals(Collections.singletonList(pho), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("bún/phở");
        assertEquals(Arrays.asList(bun, pho), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("chien");
        assertEquals(Collections.singletonList(fried), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("bột chiên");
        assertEquals(Arrays.asList(fried, grilled), viewModel.filterRecipes(dishes));
        viewModel.setSearchQuery("kho");
        assertEquals(Collections.singletonList(braised), viewModel.filterRecipes(dishes));
    }

    private static Recipe dish(String name, String category, String... ingredients) {
        return new Recipe(name, name, "", "20 phút", "Dễ", 20, "Không giới hạn",
                Collections.singletonList(category), Arrays.asList(ingredients));
    }
}
