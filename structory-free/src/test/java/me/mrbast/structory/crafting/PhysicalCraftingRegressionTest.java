package me.mrbast.structory.crafting;

import me.mrbast.structory.crafting.recipe.*;
import me.mrbast.structory.crafting.recipe.ingredient.Ingredient;
import me.mrbast.structory.crafting.recipe.ingredient.ItemIngredient;
import me.mrbast.structory.crafting.recipe.result.Result;
import me.mrbast.structory.structure.StructureInstance;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PhysicalCraftingRegressionTest {
    // Only the recipe boundary is exercised; a real StructureInstance needs a live JavaPlugin.
    private final StructureInstance instance = null;
    private final Crafting crafting = mock(Crafting.class);
    private final RecipeContext context = new RecipeContext(null, crafting, instance);
    private final RecipeSlot first = mock(RecipeSlot.class);
    private final RecipeSlot second = mock(RecipeSlot.class);

    private void slots(int occupied) {
        when(crafting.getNonEmptyRecipeSlots()).thenReturn(occupied);
        when(crafting.size()).thenReturn(2);
        when(crafting.getRecipeSlot(0)).thenReturn(Optional.of(first));
        when(crafting.getRecipeSlot(1)).thenReturn(Optional.of(second));
        when(crafting.hasFound(Set.of(0, 1))).thenReturn(true);
    }

    @Test void twoRequirementsMustMatchTwoDifferentSlots() {
        slots(2);
        ItemIngredient a = mock(ItemIngredient.class);
        ItemIngredient b = mock(ItemIngredient.class);
        when(a.check(instance, first)).thenReturn(true);
        when(b.check(instance, first)).thenReturn(true);
        when(b.check(instance, second)).thenReturn(true);
        StructureRecipe recipe = new StructureRecipe(List.of(a, b));
        assertTrue(recipe.accept(context));
        verify(b, never()).check(instance, first);
        verify(b).check(instance, second);
        verify(a, never()).consume(context);
        verify(b, never()).consume(context);
    }

    @Test void oneSlotCannotFundTwoRequirements() {
        slots(2);
        ItemIngredient a = mock(ItemIngredient.class);
        ItemIngredient b = mock(ItemIngredient.class);
        when(a.check(instance, first)).thenReturn(true);
        when(b.check(instance, first)).thenReturn(true);
        assertFalse(new StructureRecipe(List.of(a,b)).accept(context));
        verify(a, never()).consume(context);
        verify(b, never()).consume(context);
    }

    @Test void missingOrExtraItemsRejectBeforeIngredientChecks() {
        ItemIngredient ingredient = mock(ItemIngredient.class);
        StructureRecipe recipe = new StructureRecipe(List.of(ingredient));
        slots(0);
        assertFalse(recipe.accept(context));
        slots(2);
        assertFalse(recipe.accept(context));
        verifyNoInteractions(ingredient);
    }

    @Test void failingNonItemRequirementPreventsAcceptance() {
        when(crafting.getNonEmptyRecipeSlots()).thenReturn(0);
        Ingredient condition = mock(Ingredient.class);
        StructureRecipe recipe = new StructureRecipe(List.of(condition));
        assertFalse(recipe.accept(context));
        verify(condition).check(context);
        verify(condition, never()).consume(context);
        when(condition.check(context)).thenReturn(true);
        assertTrue(recipe.accept(context));
    }

    @Test void resultSetGrantsEachDistinctHandlerExactlyOncePerExplicitResult() {
        Result a = mock(Result.class);
        Result b = mock(Result.class);
        StructureRecipe recipe = new StructureRecipe();
        recipe.getCrafter().add(a);
        recipe.getCrafter().add(a);
        recipe.getCrafter().add(b);
        verifyNoInteractions(a, b);
        recipe.result(context);
        verify(a).craft(context);
        verify(b).craft(context);
    }

    @Test void nonConsumingNonItemIngredientIsNotCharged() {
        Ingredient consuming = mock(Ingredient.class);
        Ingredient catalyst = mock(Ingredient.class);
        when(consuming.doConsume()).thenReturn(true);
        when(catalyst.doConsume()).thenReturn(false);
        StructureRecipe recipe = new StructureRecipe(List.of(consuming, catalyst));
        recipe.consume(context);
        verify(consuming).consume(context);
        verify(catalyst, never()).consume(context);
    }

    @Test void deterministicTitleOnlyKeysAreNullSafe() {
        DeterministicItem a = new DeterministicItem(null, "Token", 0, 1);
        DeterministicItem b = new DeterministicItem(null, "Token", 0, 1);
        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, new DeterministicItem(null, "Other", 0, 1));
    }

    @Test void titleAndModelAreIndexedBeforeTheFirstCraft() {
        ItemIngredient ingredient = new ItemIngredient().title("Catalyst");
        ingredient.model(12);
        assertTrue(ingredient.hasDeterministic());
        assertEquals("Catalyst", ingredient.getDeterministicItem().getTitle());
        assertEquals(12L, ingredient.getDeterministicItem().getModelData());
    }
    @Test void deterministicIndexMissDoesNotHideValidDiscoveredRecipe() {
        Recipe candidate = mock(Recipe.class);
        when(candidate.accept(context)).thenReturn(true);
        assertSame(candidate, Crafting.selectRecipe(List.of(), List.of(candidate),
                ignored -> true, context).orElseThrow());
        verify(candidate).accept(context);
    }

    @Test void undiscoveredRecipeIsNotEvaluatedEvenIfIndexed() {
        Recipe hidden = mock(Recipe.class);
        Recipe visible = mock(Recipe.class);
        when(visible.accept(context)).thenReturn(true);
        assertSame(visible, Crafting.selectRecipe(List.of(hidden), List.of(hidden, visible),
                recipe -> recipe == visible, context).orElseThrow());
        verifyNoInteractions(hidden);
    }

    @Test void rejectedIndexedCandidateIsNotEvaluatedAgainInFallback() {
        Recipe rejected = mock(Recipe.class);
        Recipe accepted = mock(Recipe.class);
        when(accepted.accept(context)).thenReturn(true);
        assertSame(accepted, Crafting.selectRecipe(List.of(rejected), List.of(rejected, accepted),
                ignored -> true, context).orElseThrow());
        verify(rejected).accept(context);
        verify(accepted).accept(context);
    }

    @Test void noAcceptedRecipeReturnsEmptyAndNeverConsumes() {
        Recipe rejected = mock(Recipe.class);
        assertTrue(Crafting.selectRecipe(List.of(rejected), List.of(rejected),
                ignored -> true, context).isEmpty());
        verify(rejected).accept(context);
        verify(rejected, never()).consume(context);
        verify(rejected, never()).result(context);
    }
}
