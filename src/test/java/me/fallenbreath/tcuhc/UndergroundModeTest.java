package me.fallenbreath.tcuhc;

import me.fallenbreath.tcuhc.options.Options;
import me.fallenbreath.tcuhc.recipe.RecipeProBow;
import me.fallenbreath.tcuhc.task.Task;
import net.minecraft.inventory.CraftingInventory;
import net.minecraft.screen.ScreenHandler;
import me.fallenbreath.tcuhc.task.TaskNetherCave;
import me.fallenbreath.tcuhc.task.TaskScoreboard;
import me.fallenbreath.tcuhc.util.BookNBT;
import me.fallenbreath.tcuhc.util.Position;
import net.minecraft.Bootstrap;
import net.minecraft.datafixer.Schemas;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import net.minecraft.SharedConstants;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageSources;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.passive.VillagerEntity;
import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.entity.player.PlayerInventory;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.Potions;
import net.minecraft.util.ActionResult;
import org.mockito.MockedConstruction;
import net.minecraft.enchantment.EnchantmentHelper;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.world.chunk.WorldChunk;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.scoreboard.ScoreboardCriterion;
import net.minecraft.scoreboard.ScoreboardObjective;
import net.minecraft.server.PlayerManager;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.registry.BuiltinRegistries;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.scoreboard.ScoreHolder;
import net.minecraft.util.DyeColor;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.village.TradeOfferList;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;
import net.minecraft.world.PersistentStateManager;
import net.minecraft.util.math.Box;
import net.minecraft.world.border.WorldBorder;
import org.junit.jupiter.api.*;
import org.mockito.ArgumentCaptor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

public class UndergroundModeTest {
	private static RegistryWrapper.WrapperLookup registries;
	private static RegistryWrapper.Impl<Enchantment> enchantments;
	private ServerWorld world;
	private ServerPlayerEntity player;
	private ArrowEntity arrow;
	private WorldBorder border;
	private final Vec3d hit = new Vec3d(0, -23.5, 0.5);

	@BeforeAll
	public static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
		registries = BuiltinRegistries.createWrapperLookup();
		enchantments = registries.getWrapperOrThrow(RegistryKeys.ENCHANTMENT);
	}

	@BeforeEach
	public void setup() {
		UhcGameManager game = mock(UhcGameManager.class);
		UhcGameManager.instance = game;
		when(game.isGamePlaying()).thenReturn(true);
		when(game.getUndergroundFinalCenter()).thenReturn(new BlockPos(-30, -44, 40));
		Options options = mock(Options.class);
		when(game.getOptions()).thenReturn(options);
		when(options.getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.UNDERGROUND);
		world = mock(ServerWorld.class);
		border = new WorldBorder();
		border.setSize(100);
		when(world.getWorldBorder()).thenReturn(border);
		when(world.getBottomY()).thenReturn(-64);
		when(world.getBlockState(any(BlockPos.class))).thenReturn(Blocks.DEEPSLATE.getDefaultState());
		player = mock(ServerPlayerEntity.class);
		arrow = mock(ArrowEntity.class);
		when(arrow.getWorld()).thenReturn(world);
		DynamicRegistryManager manager = mock(DynamicRegistryManager.class);
		when(manager.getWrapperOrThrow(RegistryKeys.ENCHANTMENT)).thenReturn(enchantments);
		when(world.getRegistryManager()).thenReturn(manager);
		when(player.getRegistryManager()).thenReturn(manager);
		when(player.getServerWorld()).thenReturn(world);
		when(arrow.getVelocity()).thenReturn(new Vec3d(1, 0, 0));
		Set<String> tags = new HashSet<>();
		when(arrow.getCommandTags()).thenReturn(tags);
		when(arrow.addCommandTag(anyString())).thenAnswer(call -> tags.add(call.getArgument(0)));
	}

	@AfterEach
	public void resetManager() {
		UhcGameManager.instance = null;
	}

	private List<ItemStack> kit() {
		UndergroundMode.giveKit(player);
		ArgumentCaptor<ItemStack> stacks = ArgumentCaptor.forClass(ItemStack.class);
		verify(player, times(6)).giveItemStack(stacks.capture());
		return stacks.getAllValues();
	}

	@Test
	public void undergroundEffectsCoverEveryoneAndRecoverAfterClearing() {
		PlayerManager online = mock(PlayerManager.class);
		when(UhcGameManager.instance.getServerPlayerManager()).thenReturn(online);
		ServerPlayerEntity spectator = mock(ServerPlayerEntity.class);
		when(spectator.isSpectator()).thenReturn(true);
		when(online.getPlayerList()).thenReturn(Arrays.asList(player, spectator));
		UndergroundMode.maintainEffects();
		ArgumentCaptor<StatusEffectInstance> effect = ArgumentCaptor.forClass(StatusEffectInstance.class);
		verify(player, times(2)).addStatusEffect(effect.capture());
		verify(spectator, times(2)).addStatusEffect(effect.capture());
		for (int i = 0; i < 4; i += 2) {
			StatusEffectInstance vision = effect.getAllValues().get(i);
			StatusEffectInstance jump = effect.getAllValues().get(i + 1);
			assertSame(StatusEffects.NIGHT_VISION, vision.getEffectType());
			assertEquals(0, vision.getAmplifier());
			assertSame(StatusEffects.JUMP_BOOST, jump.getEffectType());
			assertEquals(1, jump.getAmplifier());
			for (StatusEffectInstance applied : Arrays.asList(vision, jump)) {
				assertEquals(600, applied.getDuration());
				assertFalse(applied.shouldShowParticles());
			}
		}

		when(player.getStatusEffect(StatusEffects.NIGHT_VISION)).thenReturn(effect.getAllValues().get(0))
				.thenReturn(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 300)).thenReturn(null);
		when(player.getStatusEffect(StatusEffects.JUMP_BOOST)).thenReturn(effect.getAllValues().get(1))
				.thenReturn(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 300, 1)).thenReturn(null);
		UndergroundMode.maintainEffects();
		verify(player, times(2)).addStatusEffect(any(StatusEffectInstance.class));
		UndergroundMode.maintainEffects();
		verify(player, times(4)).addStatusEffect(any(StatusEffectInstance.class));
		UndergroundMode.maintainEffects();
		verify(player, times(6)).addStatusEffect(any(StatusEffectInstance.class));
	}

	@Test
	public void upgradeWeakJumpBoostButKeepStrongerBoost() {
		PlayerManager online = mock(PlayerManager.class);
		when(UhcGameManager.instance.getServerPlayerManager()).thenReturn(online);
		when(online.getPlayerList()).thenReturn(Collections.singletonList(player));
		when(player.getStatusEffect(StatusEffects.NIGHT_VISION)).thenReturn(new StatusEffectInstance(StatusEffects.NIGHT_VISION, 600));
		when(player.getStatusEffect(StatusEffects.JUMP_BOOST))
				.thenReturn(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 100, 2))
				.thenReturn(new StatusEffectInstance(StatusEffects.JUMP_BOOST, 1200, 0));
		UndergroundMode.maintainEffects();
		verify(player, never()).addStatusEffect(any(StatusEffectInstance.class));
		UndergroundMode.maintainEffects();
		verify(player).addStatusEffect(argThat(effect -> effect.getEffectType() == StatusEffects.JUMP_BOOST && effect.getAmplifier() == 1));
	}

	@Test
	public void noEffectsOutsideActiveUndergroundGame() {
		UhcGameManager game = UhcGameManager.instance;
		when(game.isGamePlaying()).thenReturn(false);
		UndergroundMode.maintainEffects();
		when(game.isGamePlaying()).thenReturn(true);
		when(game.getOptions().getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.NORMAL);
		UndergroundMode.maintainEffects();
		when(game.getOptions().getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.UNDERGROUND);
		when(game.hasGameEnded()).thenReturn(true);
		UndergroundMode.maintainEffects();
		verify(game, never()).getServerPlayerManager();
	}

	@Test
	public void teamRoomHasLightAndSealedWallsBelowGround() {
		UhcGameManager game = UhcGameManager.instance;
		when(game.getOverWorld()).thenReturn(world);
		when(game.buildSmallHouse(any(), any())).thenCallRealMethod();
		BlockPos chest = game.buildSmallHouse(new BlockPos(25, -24, 10), DyeColor.RED);
		assertEquals(new BlockPos(25, -24, 10), chest);
		verify(world).setBlockState(chest, Blocks.CHEST.getDefaultState());
		verify(world).setBlockState(chest.up(3), Blocks.SEA_LANTERN.getDefaultState());
		verify(world).setBlockState(chest.east(3), Blocks.RED_STAINED_GLASS.getDefaultState());
		verify(world).setBlockState(chest.east(), Blocks.AIR.getDefaultState());
	}

	@Test
	public void finalBorderConvergesUnderground() {
		UhcGameManager game = UhcGameManager.instance;
		UhcPlayerManager players = mock(UhcPlayerManager.class);
		when(game.getUhcPlayerManager()).thenReturn(players);
		when(players.getCombatPlayers()).thenReturn(Collections.emptyList());
		when(game.getOverWorld()).thenReturn(world);
		when(world.getTopY()).thenReturn(320);
		Scoreboard board = new Scoreboard();
		ScoreboardObjective objective = board.addObjective(TaskScoreboard.scoreName, ScoreboardCriterion.DUMMY,
				Text.literal("Time"), ScoreboardCriterion.RenderType.INTEGER, true, null);
		when(game.getMainScoreboard()).thenReturn(board);
		when(game.getOptions().getIntegerOptionValue("borderFinal")).thenReturn(50);
		int start = Options.instance.getIntegerOptionValue("gameTime") - Options.instance.getIntegerOptionValue("caveCloseTime");
		int duration = Options.instance.getIntegerOptionValue("gameTime");
		int finalSeconds = Math.max(start, 50);
		when(game.getGameTimeRemaining()).thenReturn(duration, (duration + start) / 2, start, start - finalSeconds);
		BlockPos needle = kit().get(5).get(DataComponentTypes.LODESTONE_TRACKER).target().orElseThrow().pos();
		TaskNetherCave timer = new TaskNetherCave();
		timer.onTimer();
		assertEquals("-64～100", board.getScore(ScoreHolder.fromName("安全高度范围："), objective).getNumberFormat().format(-3).getString());
		timer.onTimer();
		assertEquals("-64～38", board.getScore(ScoreHolder.fromName("安全高度范围："), objective).getNumberFormat().format(-3).getString());
		timer.onTimer();
		assertEquals("-64～-24", board.getScore(ScoreHolder.fromName("安全高度范围："), objective).getNumberFormat().format(-3).getString());
		timer.onTimer();
		assertEquals("-64～-24", board.getScore(ScoreHolder.fromName("安全高度范围："), objective).getNumberFormat().format(-3).getString());
		assertEquals(needle.getX(), border.getCenterX(), 0);
		assertEquals(needle.getZ(), border.getCenterZ(), 0);
	}

	@Test
	public void undergroundFallsUseFiveBlockThresholdAndFractionalDamage() {
		assertTrue(UndergroundMode.safeFall(4.5F));
		assertTrue(UndergroundMode.safeFall(5.0F));
		assertFalse(UndergroundMode.safeFall(5.01F));
		assertEquals(1.0F, UndergroundMode.fallDamage(3.0F), 0.0001F);
		assertEquals(4.0F / 3, UndergroundMode.fallDamage(4.0F), 0.0001F);
		when(UhcGameManager.instance.getOptions().getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.NORMAL);
		assertFalse(UndergroundMode.safeFall(4.5F));
		assertEquals(4.0F, UndergroundMode.fallDamage(4.0F), 0.0001F);
	}

	@Test
	public void ceilingDescendsFromStartAndStopsAboveBedrock() {
		assertEquals(100, UndergroundMode.ceiling(0, 5100));
		assertEquals(38, UndergroundMode.ceiling(2550, 5100));
		assertEquals(-24, UndergroundMode.ceiling(5100, 5100));
		assertEquals(-24, UndergroundMode.ceiling(9999, 5100));
	}

	@Test
	public void cachesAndIndividualRoomsUseMultipleDepths() {
		Set<Integer> heights = new HashSet<>();
		java.util.Random random = new java.util.Random(42);
		for (int x = -2; x < 2; x++) {
			int height = UndergroundCaches.cacheHeight(x, 0, 1234L, random);
			assertTrue(height >= -56 && height <= 35);
			heights.add(height);
		}
		assertEquals(4, heights.size());
		heights.clear();
		BlockPos anchor = new BlockPos(0, 255, 135);
		for (int i = 0; i < UndergroundMode.SPAWN_LAYERS; i++) {
			int height = UndergroundMode.spawnSite(anchor, i, i).getY();
			for (int other : heights) assertTrue(Math.abs(height - other) >= 5);
			heights.add(height);
		}
		assertFalse(UndergroundMode.spawnSite(anchor, 0, 0).equals(
				UndergroundMode.spawnSite(anchor, UndergroundMode.SPAWN_LAYERS, UndergroundMode.SPAWN_LAYERS)));
	}

	@Test
	public void respawnUsesIndividualLayersInsideCurrentCircle() {
		when(world.isAir(any())).thenReturn(true);
		when(player.getSpawnPointPosition()).thenReturn(new BlockPos(0, 16, 0));
		when(UhcGameManager.instance.getUndergroundCeiling()).thenReturn(100);
		assertEquals(16, UndergroundMode.respawn(world, player, null).getY());
		when(UhcGameManager.instance.getUndergroundCeiling()).thenReturn(-24);
		when(player.getId()).thenReturn(2, 3);
		int first = UndergroundMode.respawn(world, player, null).getY();
		int second = UndergroundMode.respawn(world, player, null).getY();
		assertTrue(first >= -58 && first <= -26);
		assertTrue(second >= -58 && second <= -26);
		assertNotEquals(first, second);
	}

	@Test
	public void startingKit() {
		List<ItemStack> items = kit();
		verify(player).setExperienceLevel(100);
		verify(player).setExperiencePoints(0);
		verify(player, never()).addExperienceLevels(anyInt());
		assertTrue(items.get(0).isOf(Items.DIAMOND_PICKAXE));
		assertEquals(100, EnchantmentHelper.getLevel(enchantments.getOrThrow(Enchantments.EFFICIENCY), items.get(0)));
		assertTrue(items.get(1).isOf(Items.TNT));
		assertEquals(64, items.get(1).getCount());
		assertTrue(items.get(2).isOf(Items.FLINT_AND_STEEL));
		assertTrue(items.get(3).isOf(Items.BOW));
		assertEquals(1, EnchantmentHelper.getLevel(enchantments.getOrThrow(Enchantments.INFINITY), items.get(3)));
		assertTrue(items.get(4).isOf(Items.ARROW));
		ItemStack compass = items.get(5);
		assertTrue(compass.isOf(Items.COMPASS));
		var tracker = compass.get(DataComponentTypes.LODESTONE_TRACKER);
		assertSame(World.OVERWORLD, tracker.target().orElseThrow().dimension());
		assertFalse(tracker.tracked());
		compass.inventoryTick(world, player, 5, true);
		assertEquals(UhcGameManager.instance.getUndergroundFinalCenter(), compass.get(DataComponentTypes.LODESTONE_TRACKER).target().orElseThrow().pos());
	}

	@Test
	public void finalCenterUsesBorderSizeAtThePlannedTime() {
		Options options = UhcGameManager.instance.getOptions();
		when(options.getIntegerOptionValue("gameTime")).thenReturn(5400);
		when(options.getIntegerOptionValue("borderStart")).thenReturn(300);
		when(options.getIntegerOptionValue("borderEnd")).thenReturn(100);
		when(options.getIntegerOptionValue("borderStartTime")).thenReturn(1800);
		when(options.getIntegerOptionValue("borderEndTime")).thenReturn(4800);
		when(options.getIntegerOptionValue("caveCloseTime")).thenReturn(5100, 3300, 1200);
		Random random = mock(Random.class);
		assertEquals(new BlockPos(-50, -44, -50), TaskNetherCave.planUndergroundCenter(options, random));
		assertEquals(new BlockPos(-100, -44, -100), TaskNetherCave.planUndergroundCenter(options, random));
		assertEquals(new BlockPos(-150, -44, -150), TaskNetherCave.planUndergroundCenter(options, random));
	}

	@Test
	public void markedOffhandCompassBindsToThisRoundAndShowsDistanceAndDescent() {
		ItemStack ordinary = new ItemStack(Items.COMPASS);
		ItemStack test = new ItemStack(Items.COMPASS);
		UndergroundItems.mark(test, "TcUhcFinalCompass");
		when(player.getMainHandStack()).thenReturn(ordinary);
		when(player.getOffHandStack()).thenReturn(test);
		when(player.getY()).thenReturn(-10.0, -30.0);
		BlockPos center = UhcGameManager.instance.getUndergroundFinalCenter();
		FinalCircleCompass.guide(player, center);
		verify(player).sendMessage(argThat(t -> t.getString().contains("50 格") && t.getString().contains("下降 14 格")), eq(true));
		assertEquals(center, test.get(DataComponentTypes.LODESTONE_TRACKER).target().orElseThrow().pos());
		assertFalse(ordinary.contains(DataComponentTypes.LODESTONE_TRACKER));
		FinalCircleCompass.guide(player, center);
		verify(player).sendMessage(argThat(t -> t.getString().contains("已到终圈高度")), eq(true));
	}

	@Test
	public void reviveRestoresMissingCompassWithoutDuplicatingKeptOne() {
		BlockPos center = UhcGameManager.instance.getUndergroundFinalCenter();
		PlayerInventory inventory = mock(PlayerInventory.class);
		when(player.getInventory()).thenReturn(inventory);
		when(inventory.size()).thenReturn(1);
		when(inventory.getStack(0)).thenReturn(FinalCircleCompass.create(center), ItemStack.EMPTY);
		FinalCircleCompass.restore(player, center);
		verify(player, never()).giveItemStack(any());
		FinalCircleCompass.restore(player, center);
		verify(player).giveItemStack(argThat(FinalCircleCompass::matches));
	}

	@Test
	public void ordinaryBowsAndOtherModesDoNotDetonate() {
		ItemStack bow = kit().get(3);
		ItemStack renamed = new ItemStack(Items.BOW);
		renamed.set(DataComponentTypes.CUSTOM_NAME, bow.getName());
		UndergroundMode.markArrow(renamed, arrow);
		assertFalse(UndergroundMode.detonate(arrow, new EntityHitResult(player, hit)));
		UndergroundMode.markArrow(bow, arrow);
		Options options = UhcGameManager.instance.getOptions();
		for (UhcGameManager.EnumMode mode : UhcGameManager.EnumMode.values()) {
			if (mode == UhcGameManager.EnumMode.UNDERGROUND) continue;
			when(options.getOptionValue("gameMode")).thenReturn(mode);
			assertFalse(UndergroundMode.detonate(arrow, new EntityHitResult(player, hit)));
		}
		verify(arrow, never()).discard();
	}

	@Test
	public void entityImpactExplodesWithoutDigging() {
		UndergroundMode.markArrow(kit().get(3), arrow);
		assertTrue(UndergroundMode.detonate(arrow, new EntityHitResult(player, hit)));
		verify(world).createExplosion(arrow, hit.x, hit.y, hit.z, 1.5F, World.ExplosionSourceType.TNT);
		verify(arrow).discard();
		verify(world, never()).breakBlock(any(), anyBoolean());
	}

	@Test
	public void peacefulKeepsBowAndTntBlastDamageAndAttacker() {
		when(player.getWorld()).thenReturn(world);
		when(world.getDifficulty()).thenReturn(Difficulty.PEACEFUL);
		ServerPlayerEntity shooter = mock(ServerPlayerEntity.class);
		TntEntity tnt = mock(TntEntity.class);
		var types = registries.getWrapperOrThrow(RegistryKeys.DAMAGE_TYPE);
		var owned = types.getOrThrow(DamageTypes.PLAYER_EXPLOSION);
		DamageSource bow = new DamageSource(owned, arrow, shooter);
		DamageSource primed = new DamageSource(owned, tnt, shooter);
		DamageSource unowned = new DamageSource(types.getOrThrow(DamageTypes.EXPLOSION), tnt, null);
		assertSame(bow, UndergroundMode.explosionSource(player, bow));
		UndergroundMode.markArrow(kit().get(3), arrow);
		for (DamageSource source : List.of(bow, primed, unowned)) {
			assertTrue(source.isScaledWithDifficulty());
			DamageSource adjusted = UndergroundMode.explosionSource(player, source);
			assertFalse(adjusted.isScaledWithDifficulty());
			assertSame(source.getTypeRegistryEntry(), adjusted.getTypeRegistryEntry());
			assertSame(source.getSource(), adjusted.getSource());
			assertSame(source.getAttacker(), adjusted.getAttacker());
		}
		arrow.addCommandTag(ProBow.PRO_ARROW);
		assertFalse(UndergroundMode.explosionSource(player, bow).isScaledWithDifficulty());
	}

	@Test
	public void bowAndMeleeMultipliersApplyIndependentlyToUndergroundPlayerHits() {
		Options options = UhcGameManager.instance.getOptions();
		when(options.getFloatOptionValue("undergroundBowDamageMultiplier")).thenReturn(0.25f);
		when(options.getFloatOptionValue("undergroundMeleeDamageMultiplier")).thenReturn(1.5f);
		var types = registries.getWrapperOrThrow(RegistryKeys.DAMAGE_TYPE);
		var blast = new DamageSource(types.getOrThrow(DamageTypes.PLAYER_EXPLOSION), arrow, player);
		var self = new DamageSource(types.getOrThrow(DamageTypes.EXPLOSION), arrow, null);
		var melee = new DamageSource(types.getOrThrow(DamageTypes.PLAYER_ATTACK), player);
		assertEquals(22f, UndergroundMode.combatDamage(blast, 22f));
		UndergroundMode.markArrow(kit().get(3), arrow);
		assertEquals(5.5f, UndergroundMode.combatDamage(blast, 22f));
		assertEquals(2f, UndergroundMode.combatDamage(self, 8f));
		arrow.addCommandTag(ProBow.PRO_ARROW);
		assertEquals(3.75f, UndergroundMode.combatDamage(blast, 15f));
		assertEquals(9f, UndergroundMode.combatDamage(melee, 6f));

		when(options.getFloatOptionValue("undergroundBowDamageMultiplier")).thenReturn(0f);
		assertEquals(0f, UndergroundMode.combatDamage(blast, 15f));
		assertEquals(9f, UndergroundMode.combatDamage(melee, 6f));
		when(options.getFloatOptionValue("undergroundMeleeDamageMultiplier")).thenReturn(0f);
		assertEquals(0f, UndergroundMode.combatDamage(melee, 6f));
		when(UhcGameManager.instance.isGamePlaying()).thenReturn(false);
		assertEquals(15f, UndergroundMode.combatDamage(blast, 15f));
		assertEquals(6f, UndergroundMode.combatDamage(melee, 6f));
		when(UhcGameManager.instance.isGamePlaying()).thenReturn(true);
		when(options.getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.BOMBER);
		assertEquals(15f, UndergroundMode.combatDamage(blast, 15f));
		assertEquals(6f, UndergroundMode.combatDamage(melee, 6f));
	}

	@Test
	public void damageMultipliersLeaveTntProjectilesMobsAndThornsAlone() {
		var types = registries.getWrapperOrThrow(RegistryKeys.DAMAGE_TYPE);
		UndergroundMode.markArrow(kit().get(3), arrow);
		for (DamageSource source : List.of(
				new DamageSource(types.getOrThrow(DamageTypes.PLAYER_EXPLOSION), mock(TntEntity.class), player),
				new DamageSource(types.getOrThrow(DamageTypes.EXPLOSION), mock(TntEntity.class), null),
				new DamageSource(types.getOrThrow(DamageTypes.ARROW), arrow, player),
				new DamageSource(types.getOrThrow(DamageTypes.TRIDENT), arrow, player),
				new DamageSource(types.getOrThrow(DamageTypes.MOB_ATTACK), mock(VillagerEntity.class)),
				new DamageSource(types.getOrThrow(DamageTypes.THORNS), player))) {
			assertEquals(12f, UndergroundMode.combatDamage(source, 12f));
		}
	}

	@Test
	public void onlyTheOwnerTakesAnUnattributedBlast() {
		when(player.getWorld()).thenReturn(world);
		when(world.getDifficulty()).thenReturn(Difficulty.HARD);
		DamageSources sources = mock(DamageSources.class);
		when(player.getDamageSources()).thenReturn(sources);
		var types = registries.getWrapperOrThrow(RegistryKeys.DAMAGE_TYPE);
		UndergroundMode.markArrow(kit().get(3), arrow);
		for (var direct : List.of(arrow, mock(TntEntity.class))) {
			DamageSource blast = new DamageSource(types.getOrThrow(DamageTypes.PLAYER_EXPLOSION), direct, player);
			DamageSource self = new DamageSource(types.getOrThrow(DamageTypes.EXPLOSION), direct, null);
			when(sources.explosion(direct, null)).thenReturn(self);
			assertSame(self, UndergroundMode.explosionSource(player, blast));
			assertSame(player, blast.getAttacker());
			ServerPlayerEntity other = mock(ServerPlayerEntity.class);
			when(other.getWorld()).thenReturn(world);
			assertSame(blast, UndergroundMode.explosionSource(other, blast));
		}
	}

	@Test
	public void explosionFixLeavesOtherSourcesDifficultiesAndModesAlone() {
		when(player.getWorld()).thenReturn(world);
		var types = registries.getWrapperOrThrow(RegistryKeys.DAMAGE_TYPE);
		var tnt = new DamageSource(types.getOrThrow(DamageTypes.EXPLOSION), mock(TntEntity.class), null);
		for (Difficulty difficulty : List.of(Difficulty.EASY, Difficulty.NORMAL, Difficulty.HARD)) {
			when(world.getDifficulty()).thenReturn(difficulty);
			assertSame(tnt, UndergroundMode.explosionSource(player, tnt));
		}
		when(world.getDifficulty()).thenReturn(Difficulty.PEACEFUL);
		UndergroundMode.markArrow(kit().get(3), arrow);
		var hit = new DamageSource(types.getOrThrow(DamageTypes.ARROW), arrow, player);
		var otherBlast = new DamageSource(types.getOrThrow(DamageTypes.EXPLOSION));
		assertSame(hit, UndergroundMode.explosionSource(player, hit));
		assertSame(otherBlast, UndergroundMode.explosionSource(player, otherBlast));
		when(UhcGameManager.instance.isGamePlaying()).thenReturn(false);
		assertSame(tnt, UndergroundMode.explosionSource(player, tnt));
		when(UhcGameManager.instance.isGamePlaying()).thenReturn(true);
		when(UhcGameManager.instance.getOptions().getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.NORMAL);
		assertSame(tnt, UndergroundMode.explosionSource(player, tnt));
	}

	@Test
	public void tunnelCrossesAirAndStopsAtBedrock() {
		Set<BlockPos> removed = new HashSet<>();
		when(world.breakBlock(any(), eq(false))).thenAnswer(call -> removed.add(((BlockPos)call.getArgument(0)).toImmutable()));
		when(world.getBlockState(any())).thenAnswer(call -> {
			int x = ((BlockPos)call.getArgument(0)).getX();
			return (x == 2 ? Blocks.AIR : x == 5 ? Blocks.BEDROCK : Blocks.DEEPSLATE).getDefaultState();
		});
		UndergroundMode.markArrow(kit().get(3), arrow);
		assertTrue(UndergroundMode.detonate(arrow, new BlockHitResult(hit, Direction.WEST, BlockPos.ofFloored(hit), false)));
		assertTrue(removed.contains(new BlockPos(4, -25, 0)));
		assertTrue(removed.contains(new BlockPos(4, -24, 0)));
		assertFalse(removed.stream().anyMatch(pos -> pos.getX() >= 5 || pos.getX() == 2));
	}

	@Test
	public void surfaceRevivalFindsSafeGroundInsideBorder() {
		Position surface = new Position(new Vec3d(150, 75, 150), World.OVERWORLD, 0, 0);
		when(world.isAir(any())).thenReturn(true);
		BlockPos feet = UndergroundMode.respawn(world, player, surface);
		assertTrue(border.contains(feet));
		assertTrue(feet.getY() >= UndergroundMode.FINAL_MIN_Y && feet.getY() < 0);
		verify(world, never()).setBlockState(any(), any());
	}

	@Test
	public void blockedSpawnGetsAirAndFloor() {
		BlockPos home = new BlockPos(0, -24, 0);
		when(player.getSpawnPointPosition()).thenReturn(home);
		assertEquals(home, UndergroundMode.respawn(world, player, null));
		verify(world).setBlockState(home, Blocks.AIR.getDefaultState());
		verify(world).setBlockState(home.up(), Blocks.AIR.getDefaultState());
		verify(world).setBlockState(home.down(), Blocks.STONE.getDefaultState());
	}

	@Test
	public void cacheRoomsHaveColorCodedPotionsAndOneDeployer() {
		BlockPos center = new BlockPos(12, -24, 12);
		Set<RegistryEntry<Potion>> potions = new HashSet<>();
		for (UndergroundCaches.Kind kind : UndergroundCaches.Kind.values()) {
			if (kind == UndergroundCaches.Kind.CORE) continue;
			ChestBlockEntity chest = new ChestBlockEntity(center, Blocks.CHEST.getDefaultState());
			when(world.getBlockEntity(center)).thenReturn(chest);
			assertTrue(UndergroundCaches.build(world, center, kind));
			verify(world).setBlockState(eq(center.add(2, 0, 2)), eq(kind.marker.getDefaultState()), anyInt());
			ItemStack reward = chest.getStack(11);
			assertEquals(1, reward.getCount());
			if (kind == UndergroundCaches.Kind.GOLD) {
				assertTrue(reward.isOf(Items.GOLDEN_APPLE));
			} else {
				assertTrue(reward.isOf(Items.POTION));
				assertSame(kind.potion, reward.get(DataComponentTypes.POTION_CONTENTS).potion().orElseThrow());
				potions.add(kind.potion);
			}
			assertTrue(ItemStack.areEqual(TntDeployer.create(), chest.getStack(13)));
		}
		assertEquals(new HashSet<>(Arrays.asList(Potions.FIRE_RESISTANCE, Potions.INVISIBILITY, Potions.SWIFTNESS)), potions);
	}

	@Test
	public void booksUseEveryVanillaEnchantmentAtItsMaxLevel() {
		Set<Enchantment> expected = new HashSet<>(), seen = new HashSet<>();
		enchantments.streamEntries().filter(e -> "minecraft".equals(e.registryKey().getValue().getNamespace()))
				.forEach(e -> expected.add(e.value()));
		when(world.getSeed()).thenReturn(12345L);
		int books = 0;
		for (int i = 0; i < 6000; i++) {
			BlockPos pos = new BlockPos(32 * (i % 100), -44, 32 * (i / 100));
			ChestBlockEntity chest = new ChestBlockEntity(pos, Blocks.CHEST.getDefaultState());
			UndergroundCaches.rollBook(chest, world);
			ItemStack book = chest.getStack(UndergroundCaches.BOOK_SLOT);
			if (book.isEmpty()) continue;
			books++;
			assertTrue(book.isOf(Items.ENCHANTED_BOOK));
			assertEquals(1, book.getCount());
			var stored = book.get(DataComponentTypes.STORED_ENCHANTMENTS);
			assertEquals(1, stored.getSize());
			var entry = stored.getEnchantments().iterator().next();
			assertEquals(entry.value().getMaxLevel(), stored.getLevel(entry));
			seen.add(entry.value());
		}
		assertEquals(expected, seen);
		assertTrue(books > 1850 && books < 2150, "Book count: " + books);
	}

	@Test
	public void allFiveRoomsCanRollOneExtraBookWithoutChangingRegularLoot() {
		for (UndergroundCaches.Kind kind : UndergroundCaches.Kind.values()) {
			boolean book = false, empty = false;
			for (int seed = 0; seed < 30; seed++) {
				when(world.getSeed()).thenReturn((long) seed);
				ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ORIGIN, Blocks.CHEST.getDefaultState());
				kind.fill(chest, world);
				assertTrue(ItemStack.areEqual(kind.reward(), chest.getStack(kind == UndergroundCaches.Kind.CORE ? 13 : 11)));
				ItemStack bonus = chest.getStack(UndergroundCaches.BOOK_SLOT);
				if (bonus.isEmpty()) empty = true;
				else {
					assertTrue(bonus.isOf(Items.ENCHANTED_BOOK));
					book = true;
				}
			}
			assertTrue(book && empty, kind.name());
		}
	}

	@Test
	public void oldBoxesRollOnceAndNeverRefillOrOverwritePlayerItems() {
		NbtCompound old = new NbtCompound();
		old.putLongArray("Regions", new long[]{0L});
		WorldChunk chunk = mock(WorldChunk.class);
		when(world.getChunk(0, 0)).thenReturn(chunk);
		when(world.isChunkLoaded(0, 0)).thenReturn(true);
		when(chunk.getBlockEntityPositions()).thenReturn(Collections.singleton(BlockPos.ORIGIN));
		ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ORIGIN, Blocks.CHEST.getDefaultState());
		when(world.getBlockEntity(BlockPos.ORIGIN)).thenReturn(chest);
		int slot = UndergroundCaches.BOOK_SLOT;
		long seed = 0;
		for (; seed < 100; seed++) {
			when(world.getSeed()).thenReturn(seed);
			UndergroundCaches.rollBook(chest, world);
			if (!chest.getStack(slot).isEmpty()) break;
		}
		assertTrue(seed < 100);
		when(world.getSeed()).thenReturn(seed);
		for (UndergroundCaches.Kind kind : UndergroundCaches.Kind.values()) {
			chest.clear();
			kind.fill(chest, world);
			chest.setStack(slot, ItemStack.EMPTY);
			UndergroundCaches.Visited state = UndergroundCaches.Visited.read(old);
			cachesWith(state).updateOldBooks(0, 0);
			assertTrue(chest.getStack(slot).isOf(Items.ENCHANTED_BOOK));
			chest.setStack(slot, ItemStack.EMPTY);
			cachesWith(UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries))).updateOldBooks(0, 0);
			assertTrue(chest.getStack(slot).isEmpty());
			chest.setStack(0, new ItemStack(Items.DIAMOND));
			cachesWith(UndergroundCaches.Visited.read(old)).updateOldBooks(0, 0);
			assertTrue(chest.getStack(slot).isEmpty());
			assertTrue(chest.getStack(0).isOf(Items.DIAMOND));
			chest.setStack(0, ItemStack.EMPTY);
			chest.setStack(13, ItemStack.EMPTY);
			cachesWith(UndergroundCaches.Visited.read(old)).updateOldBooks(0, 0);
			assertTrue(chest.getStack(slot).isEmpty());
		}
	}

	private UndergroundCaches cachesWith(UndergroundCaches.Visited state) {
		return cachesWith(state, 1.0f);
	}

	private UndergroundCaches cachesWith(UndergroundCaches.Visited state, float frequency) {
		return cachesWith(state, frequency, 0f);
	}

	private UndergroundCaches cachesWith(UndergroundCaches.Visited state, float frequency, float merchantFrequency) {
		PersistentStateManager manager = mock(PersistentStateManager.class);
		when(world.getPersistentStateManager()).thenReturn(manager);
		doReturn(state).when(manager).getOrCreate(any(), eq(UndergroundCaches.STATE_KEY));
		return new UndergroundCaches(world, frequency, merchantFrequency);
	}

	private static void assertOptionControls(Text page, String optionId) {
		List<String> commands = new ArrayList<>();
		page.visit((style, text) -> {
			if (style.getClickEvent() != null) commands.add(style.getClickEvent().getValue());
			return java.util.Optional.empty();
		}, net.minecraft.text.Style.EMPTY);
		for (String action : List.of("sub", "set", "add")) {
			assertTrue(commands.contains("/uhc option " + optionId + " " + action));
		}
	}

	@Test
	public void configBookOffersSeparateDamageControlsWithGameplayDefaults() {
		Options options = Options.instance;
		when(UhcGameManager.instance.getOptions()).thenReturn(options);
		var bow = options.getOption("undergroundBowDamageMultiplier").orElseThrow();
		var melee = options.getOption("undergroundMeleeDamageMultiplier").orElseThrow();
		float oldBow = bow.getFloatValue(), oldMelee = melee.getFloatValue();
		try {
			bow.reset();
			melee.reset();
			ItemStack book = BookNBT.getConfigBook(UhcGameManager.instance, 1);
			Text page = book.get(DataComponentTypes.WRITTEN_BOOK_CONTENT).pages().getFirst().raw();
			assertTrue(page.getString().contains("爆炸箭伤害 < 0.25× >"));
			assertTrue(page.getString().contains("近战伤害 < 1.0× >"));
			for (var option : List.of(bow, melee)) {
				assertFalse(Options.affectsWorldGeneration(option.getId()));
				assertOptionControls(page, option.getId());
				float initial = option.getFloatValue();
				option.incValue();
				assertEquals(initial + 0.25f, option.getFloatValue());
				option.decValue();
				assertEquals(initial, option.getFloatValue());
				option.setStringValue("0.35");
				option.decValue();
				assertEquals("0.1", options.snapshot().get(option.getId()));
				option.decValue();
				assertEquals(0f, option.getFloatValue());
				option.setStringValue("4");
				option.incValue();
				assertEquals(4f, option.getFloatValue());
				assertNotNull(option.validateStringValue("NaN"));
				assertThrows(NumberFormatException.class, () -> option.setStringValue("NaN"));
				assertEquals(4f, option.getFloatValue());
			}
		} finally {
			bow.setValue(oldBow);
			melee.setValue(oldMelee);
		}
	}

	@Test
	public void configBookControlsUndergroundChestsWithoutRequiringRegen() {
		Options options = Options.instance;
		when(UhcGameManager.instance.getOptions()).thenReturn(options);
		var option = options.getOption("undergroundChestFrequency").orElseThrow();
		float before = option.getFloatValue();
		try {
			option.reset();
			assertEquals(1.0f, option.getFloatValue());
			assertFalse(Options.affectsWorldGeneration(option.getId()));
			ItemStack book = BookNBT.getConfigBook(UhcGameManager.instance, 3);
			Text page = book.get(DataComponentTypes.WRITTEN_BOOK_CONTENT).pages().getFirst().raw();
			assertTrue(page.getString().contains("地下宝箱 < 1.0× >"));
			assertOptionControls(page, option.getId());
			option.incValue();
			assertEquals(1.25f, option.getFloatValue());
			option.decValue();
			assertEquals(1f, option.getFloatValue());
			option.setStringValue("0");
			option.decValue();
			assertEquals(0f, option.getFloatValue());
			option.setStringValue("4");
			option.incValue();
			assertEquals(4f, option.getFloatValue());
		} finally {
			option.setValue(before);
		}
	}

	@Test
	public void chestFrequencyScalesBothRoomsWithoutRerollsOrRefills() {
		when(world.getPlayers()).thenReturn(List.of(player));
		when(player.getBoundingBox()).thenReturn(new Box(0, 100, 0, 1, 102, 1));
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		when(world.getBlockEntity(any())).thenAnswer(call -> new ChestBlockEntity(call.getArgument(0), Blocks.CHEST.getDefaultState()));
		border.setSize(300);
		var state = new UndergroundCaches.Visited();
		var off = cachesWith(state, 0f);
		for (int i = 0; i < 10; i++) off.onTimer();
		verify(world, never()).setBlockState(any(), any());
		assertEquals(0, state.eligibleCount);

		var half = cachesWith(state, 0.5f);
		for (int i = 0; i < 10; i++) half.onTimer();
		assertTrue(state.regions.size() > 0 && state.regions.size() < 25);
		assertTrue(state.workshops.size() > 0 && state.workshops.size() < 25);
		clearInvocations(world);
		state = UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries));
		var same = cachesWith(state, 0.5f);
		for (int i = 0; i < 10; i++) same.onTimer();
		verify(world, never()).setBlockState(any(), any());

		var twice = cachesWith(state, 2.0f);
		for (int i = 0; i < 20; i++) twice.onTimer();
		assertEquals(50, state.regions.size());
		assertEquals(50, state.workshops.size());
		assertEquals(50, state.eligibleCount);
		clearInvocations(world);
		state = UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries));
		var reloaded = cachesWith(state, 2.0f);
		for (int i = 0; i < 20; i++) reloaded.onTimer();
		verify(world, never()).setBlockState(any(), any());
	}

	@Test
	public void reloadsCachesFromAnActualWorldDataFile(@TempDir Path directory) {
		var manager = new PersistentStateManager(directory.toFile(), Schemas.getFixer(), registries);
		var before = manager.getOrCreate(UndergroundCaches.STATE_TYPE, UndergroundCaches.STATE_KEY);
		before.regions.add(125L);
		before.workshops.add(-34L);
		before.merchants.add(-92L);
		before.pendingBookChunks.add(7L);
		before.record(UndergroundCaches.Kind.GOLD);
		manager.save();

		var reopened = new PersistentStateManager(directory.toFile(), Schemas.getFixer(), registries);
		var after = reopened.get(UndergroundCaches.STATE_TYPE, UndergroundCaches.STATE_KEY);
		assertNotNull(after);
		assertEquals(before.regions, after.regions);
		assertEquals(before.workshops, after.workshops);
		assertEquals(before.merchants, after.merchants);
		assertEquals(before.pendingBookChunks, after.pendingBookChunks);
		assertEquals(1, after.goldCount);
		assertEquals(1, after.eligibleCount);
	}

	@Test
	public void merchantOffersChargeExactPricesAndSellPlainFlightOneRockets() {
		TradeOfferList offers = UndergroundMerchant.offers();
		assertEquals(4, offers.size());
		List<ItemStack> costs = List.of(new ItemStack(Items.COBBLESTONE, 24), new ItemStack(Items.DIAMOND, 32),
				new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.DIAMOND, 10));
		List<ItemStack> results = List.of(new ItemStack(Items.OAK_LOG), new ItemStack(Items.ELYTRA),
				new ItemStack(Items.FIREWORK_ROCKET, 3), new ItemStack(Items.TRIDENT));
		for (int i = 0; i < offers.size(); i++) {
			var offer = offers.get(i);
			ItemStack payment = costs.get(i);
			assertTrue(ItemStack.areEqual(payment, offer.getDisplayedFirstBuyItem()));
			assertTrue(offer.getSecondBuyItem().isEmpty());
			assertEquals(0f, offer.getPriceMultiplier());
			assertSame(offer, offers.getValidOffer(payment, ItemStack.EMPTY, i));
			assertFalse(offer.matchesBuyItems(payment.copyWithCount(payment.getCount() - 1), ItemStack.EMPTY));
			assertTrue(offer.depleteBuyItems(payment, ItemStack.EMPTY));
			assertTrue(payment.isEmpty());
			assertTrue(ItemStack.areEqual(results.get(i), offer.getSellItem()));
		}
		var fireworks = offers.get(2).getSellItem().get(DataComponentTypes.FIREWORKS);
		assertNotNull(fireworks);
		assertEquals(1, fireworks.flightDuration());
		assertTrue(fireworks.explosions().isEmpty());
	}

	@Test
	public void merchantsGenerateOncePerRegionIndependentlyOfChestDensity() {
		when(world.getPlayers()).thenReturn(List.of(player));
		when(player.getBoundingBox()).thenReturn(new Box(0, 100, 0, 1, 102, 1));
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		when(world.spawnEntity(any(VillagerEntity.class))).thenReturn(true);
		border.setSize(300);
		var state = UndergroundCaches.Visited.read(new NbtCompound());
		try (var villagers = mockConstruction(VillagerEntity.class)) {
			var caches = cachesWith(state, 0f, 10f);
			for (int i = 0; i < 10; i++) caches.onTimer();
			assertEquals(25, state.merchants.size());
			assertEquals(25, villagers.constructed().size());
			assertTrue(state.isDirty());
			assertTrue(state.regions.isEmpty() && state.workshops.isEmpty());
			assertEquals(0, state.eligibleCount);
			for (VillagerEntity merchant : villagers.constructed()) {
				verify(merchant).setOffers(argThat(offers -> offers.size() == 4));
				verify(merchant).setAiDisabled(true);
				verify(merchant).setInvulnerable(true);
				verify(merchant).setPersistent();
				verify(world).spawnEntity(merchant);
			}
			var saved = UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries));
			var reloaded = cachesWith(saved, 0f, 10f);
			for (int i = 0; i < 10; i++) reloaded.onTimer();
			assertEquals(25, villagers.constructed().size());
		}
	}

	@Test
	public void rejectedMerchantsLeaveNoEmptyStallsOrGenerationRecords() {
		when(world.getPlayers()).thenReturn(List.of(player));
		when(player.getBoundingBox()).thenReturn(new Box(0, 100, 0, 1, 102, 1));
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		var state = new UndergroundCaches.Visited();
		try (var villagers = mockConstruction(VillagerEntity.class)) {
			cachesWith(state, 0f, 10f).onTimer();
			assertFalse(villagers.constructed().isEmpty());
			assertTrue(state.merchants.isEmpty());
			verify(world, never()).setBlockState(any(), any(), anyInt());
		}
	}

	@Test
	public void rareChestsHaveLowWeightAndWorldLimitAcrossRestarts() {
		UndergroundCaches.Visited state = new UndergroundCaches.Visited();
		Random rolls = mock(Random.class);
		when(rolls.nextInt(50)).thenReturn(49);
		for (int i = 0; i < 9; i++) {
			assertFalse(state.shouldGiveGold(rolls));
			state.record(UndergroundCaches.Kind.FIRE);
		}
		assertTrue(state.shouldGiveGold(rolls));
		state.record(UndergroundCaches.Kind.GOLD);
		assertFalse(state.shouldGiveGold(rolls));
		when(rolls.nextInt(50)).thenReturn(0);
		for (int i = 1; i < 5; i++) {
			assertTrue(state.shouldGiveGold(rolls));
			state.record(UndergroundCaches.Kind.GOLD);
		}
		UndergroundCaches.Visited saved = UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries));
		assertEquals(5, saved.goldCount);
		assertFalse(saved.shouldGiveGold(rolls));
	}

	@Test
	public void blockedShallowAndMiddleSitesRetryWithinTheirOriginalBand() {
		UndergroundCaches.Visited state = new UndergroundCaches.Visited();
		UndergroundCaches caches = cachesWith(state);
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		when(world.getBlockEntity(any())).thenAnswer(call -> new ChestBlockEntity(call.getArgument(0), Blocks.CHEST.getDefaultState()));
		border.setSize(300);
		for (int x : new int[]{2, 3}) {
			int low = -56 + x * 24;
			BlockPos blocked = new BlockPos(x * 32 + 5, low + 1, 7);
			when(world.getBlockState(blocked)).thenReturn(Blocks.WATER.getDefaultState());
			clearInvocations(world);
			assertTrue(caches.generate(x, 0, 0, blocked, new Random(x)));
			ArgumentCaptor<BlockPos> built = ArgumentCaptor.forClass(BlockPos.class);
			verify(world).setBlockState(built.capture(), eq(Blocks.CHEST.getDefaultState()));
			assertNotEquals(blocked, built.getValue());
			assertTrue(built.getValue().getY() >= low && built.getValue().getY() < low + 20);
		}
		assertEquals(2, state.eligibleCount);
	}

	@Test
	public void pristineLegacyChestIsUpdatedOnceWhileModifiedInventoriesArePreserved() {
		UndergroundCaches.Visited state = new UndergroundCaches.Visited();
		UndergroundCaches caches = cachesWith(state);
		BlockPos pos = new BlockPos(10, 24, 10);
		ChestBlockEntity chest = new ChestBlockEntity(pos, Blocks.CHEST.getDefaultState());
		when(world.getBlockEntity(pos)).thenReturn(chest);
		UndergroundCaches.Kind.SPEED.fill(chest, world);
		chest.setStack(UndergroundCaches.BOOK_SLOT, ItemStack.EMPTY);
		chest.setStack(15, UndergroundCaches.Kind.SPEED.reward());
		chest.setStack(0, new ItemStack(Items.DIAMOND));
		caches.upgrade(pos, true);
		assertTrue(chest.getStack(15).isOf(Items.POTION));
		assertEquals(0, state.goldCount);
		chest.setStack(0, ItemStack.EMPTY);
		caches.upgrade(pos, true);
		assertTrue(chest.getStack(11).isOf(Items.GOLDEN_APPLE));
		assertTrue(chest.getStack(15).isEmpty());
		assertTrue(chest.getStack(13).isOf(Items.PRISMARINE_SHARD));
		caches.upgrade(pos, true);
		assertEquals(1, state.goldCount);
		UndergroundCaches.Kind.FIRE.fill(chest, world);
		chest.setStack(UndergroundCaches.BOOK_SLOT, ItemStack.EMPTY);
		chest.setStack(15, UndergroundCaches.Kind.FIRE.reward());
		caches.upgrade(pos, false);
		assertTrue(chest.getStack(15).isEmpty());
		assertSame(Potions.FIRE_RESISTANCE, chest.getStack(11).get(DataComponentTypes.POTION_CONTENTS).potion().orElseThrow());
	}

	@Test
	public void exploringLoadedRegionsDoesNotRefillCachesAfterReturningOrReloading() {
		PersistentStateManager manager = mock(PersistentStateManager.class);
		UndergroundCaches.Visited state = new UndergroundCaches.Visited();
		when(world.getPersistentStateManager()).thenReturn(manager);
		doReturn(state).when(manager).getOrCreate(any(), eq(UndergroundCaches.STATE_KEY));
		when(world.getPlayers()).thenReturn(Collections.singletonList(player));
		when(player.isSpectator()).thenReturn(true);
		when(player.getBoundingBox()).thenReturn(new Box(0, -24, 0, 1, -22, 1));
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		ChestBlockEntity chest = mock(ChestBlockEntity.class);
		when(chest.getPos()).thenReturn(BlockPos.ORIGIN);
		when(chest.getStack(UndergroundCaches.BOOK_SLOT)).thenReturn(ItemStack.EMPTY);
		when(world.getBlockEntity(any())).thenReturn(chest);
		border.setSize(300);
		UndergroundCaches caches = new UndergroundCaches(world, 1.0f, 0f);
		caches.onTimer();
		assertEquals(3, state.regions.size());
		for (int i = 0; i < 10; i++) caches.onTimer();
		assertEquals(25, state.regions.size());
		assertEquals(25, state.workshops.size());
		assertEquals(25, state.eligibleCount);
		when(player.getBlockX()).thenReturn(320);
		caches.onTimer();
		when(player.getBlockX()).thenReturn(0);
		caches.onTimer();
		doReturn(UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries)))
				.when(manager).getOrCreate(any(), eq(UndergroundCaches.STATE_KEY));
		new UndergroundCaches(world, 1.0f, 0f).onTimer();
		verify(chest, times(25)).setStack(eq(13), argThat(ProBow::isCore));
		verify(chest, times(25)).setStack(eq(13), argThat(item -> item.isOf(Items.PRISMARINE_SHARD)));
	}

	@Test
	public void cachePlacementProtectsExistingChestAndRemembersVisitedRegions() {
		BlockPos center = new BlockPos(7, -24, 7);
		when(world.getBlockState(center.up())).thenReturn(Blocks.CHEST.getDefaultState());
		assertFalse(UndergroundCaches.build(world, center, UndergroundCaches.Kind.SPEED));
		verify(world, never()).setBlockState(any(), any(), anyInt());
		UndergroundCaches.Visited state = new UndergroundCaches.Visited();
		state.regions.add(-134657938747L);
		assertEquals(state.regions, UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries)).regions);
	}

	@Test
	public void laysFifteenPairsAndOnlyPrimesTheFarPairInAllFourDirections() {
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		BlockPos origin = new BlockPos(0, -24, 0);
		for (Direction direction : Direction.Type.HORIZONTAL) {
			clearInvocations(world);
			List<List<?>> primed = new ArrayList<>();
			try (MockedConstruction<TntEntity> tnt = mockConstruction(TntEntity.class, (entity, ctx) -> primed.add(ctx.arguments()))) {
				assertTrue(TntDeployer.deploy(world, origin, direction, player));
				assertEquals(2, tnt.constructed().size());
				verify(world, times(28)).setBlockState(any(), eq(Blocks.TNT.getDefaultState()));
				for (int lane = 0; lane < 2; lane++) {
					for (int d = 2; d <= 30; d++) {
						BlockPos pos = origin.offset(direction, d).offset(direction.rotateYClockwise(), lane);
						verify(world).setBlockState(pos, (d < 30 && d % 2 == 0 ? Blocks.TNT : Blocks.AIR).getDefaultState());
					}
					Vec3d end = Vec3d.ofBottomCenter(origin.offset(direction, 30).offset(direction.rotateYClockwise(), lane));
					assertEquals(Arrays.asList(world, end.x, end.y, end.z, player), primed.get(lane));
					verify(tnt.constructed().get(lane)).setFuse(80);
					verify(world).spawnEntity(tnt.constructed().get(lane));
				}
			}
		}
	}

	@Test
	public void blockedLineIsNeverShortenedOrConsumed() {
		ItemStack device = TntDeployer.create();
		when(player.getWorld()).thenReturn(world);
		when(player.getBlockPos()).thenReturn(new BlockPos(0, -24, 0));
		when(player.getHorizontalFacing()).thenReturn(Direction.EAST);
		when(player.canModifyBlocks()).thenReturn(true);
		ItemCooldownManager cooldown = mock(ItemCooldownManager.class);
		when(player.getItemCooldownManager()).thenReturn(cooldown);
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		assertEquals(ActionResult.PASS, TntDeployer.use(new ItemStack(Items.PRISMARINE_SHARD), player));
		border.setSize(40);
		assertEquals(ActionResult.FAIL, TntDeployer.use(device, player));
		border.setSize(100);
		BlockPos tip = new BlockPos(30, -24, 1);
		when(world.getBlockState(tip)).thenReturn(Blocks.WATER.getDefaultState(), Blocks.CHEST.getDefaultState(),
				Blocks.BEDROCK.getDefaultState());
		for (int i = 0; i < 3; i++) assertEquals(ActionResult.FAIL, TntDeployer.use(device, player));
		verify(world, never()).setBlockState(any(), any());
		verify(world, never()).spawnEntity(any());
		assertEquals(1, device.getCount());
		when(world.getBlockState(tip)).thenReturn(Blocks.AIR.getDefaultState());
		try (MockedConstruction<TntEntity> ignored = mockConstruction(TntEntity.class)) {
			assertEquals(ActionResult.SUCCESS, TntDeployer.use(device, player));
		}
		assertTrue(device.isEmpty());
		verify(cooldown).set(Items.PRISMARINE_SHARD, 80);
	}

	@Test
	public void workshopContainsOneCoreOneMobilityItemAndABench() {
		BlockPos center = new BlockPos(3, -6, 7);
		ChestBlockEntity chest = new ChestBlockEntity(center, Blocks.CHEST.getDefaultState());
		when(world.getBlockEntity(center)).thenReturn(chest);
		assertTrue(UndergroundCaches.build(world, center, UndergroundCaches.Kind.CORE));
		verify(world).setBlockState(center.north(), Blocks.CRAFTING_TABLE.getDefaultState());
		for (int slot = 0; slot < chest.size(); slot++) {
			if (slot != 13 && slot != 15 && slot != UndergroundCaches.BOOK_SLOT) assertTrue(chest.getStack(slot).isEmpty());
		}
		assertTrue(ItemStack.areEqual(chest.getStack(15), UndergroundCaches.workshopReward(0, center)));
		assertEquals(1, chest.getStack(15).getCount());
		assertTrue(ProBow.isCore(chest.getStack(13)));
		assertEquals(1, chest.getStack(13).getCount());
		int fruits = 0;
		for (int i = 0; i < 512; i++) {
			ItemStack item = UndergroundCaches.workshopReward(42, center.add(i * 32, 0, 0));
			if (item.isOf(Items.ENDER_PEARL)) continue;
			assertTrue(ItemStack.areEqual(new ItemStack(Items.CHORUS_FRUIT), item));
			fruits++;
		}
		assertTrue(fruits > 200 && fruits < 312);
	}

	@Test
	public void legacyWorkshopsGainOnlyOneRewardAcrossRestarts() {
		NbtCompound old = new NbtCompound();
		old.putLongArray("Workshops", new long[]{0L});
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		for (int scenario = 0; scenario < 3; scenario++) {
			UndergroundCaches.Visited state = UndergroundCaches.Visited.read(old);
			ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ORIGIN, Blocks.CHEST.getDefaultState());
			UndergroundCaches.nameChest(chest, UndergroundCaches.Kind.CORE);
			if (scenario != 1) chest.setStack(13, ProBow.core());
			if (scenario == 2) chest.setStack(15, new ItemStack(Items.DIAMOND));
			when(world.getBlockEntity(any())).thenReturn(chest);
			cachesWith(state).prepareWorkshop(0, 0, 0, new Random(42));
			if (scenario == 0) {
				assertTrue(chest.getStack(15).isOf(Items.ENDER_PEARL) || chest.getStack(15).isOf(Items.CHORUS_FRUIT));
				assertEquals(1, chest.getStack(15).getCount());
				chest.setStack(15, ItemStack.EMPTY);
			} else if (scenario == 1) {
				assertTrue(chest.isEmpty());
			} else {
				assertTrue(chest.getStack(15).isOf(Items.DIAMOND));
				chest.setStack(15, ItemStack.EMPTY);
			}
			UndergroundCaches.Visited saved = UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries));
			cachesWith(saved).prepareWorkshop(0, 0, 0, new Random(42));
			assertTrue(chest.getStack(15).isEmpty());
		}
		verify(world, never()).setBlockState(any(), any());
	}

	@Test
	public void pearlEraWorkshopsRollOnceWithoutReplacingTakenPearls() {
		NbtCompound old = new NbtCompound();
		old.putLongArray("Workshops", new long[]{0L});
		old.putLongArray("PendingPearls", new long[0]);
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		boolean sawFruit = false;
		for (int i = 0; i < 12; i++) {
			UndergroundCaches.Visited state = UndergroundCaches.Visited.read(old);
			ChestBlockEntity chest = new ChestBlockEntity(BlockPos.ORIGIN, Blocks.CHEST.getDefaultState());
			UndergroundCaches.nameChest(chest, UndergroundCaches.Kind.CORE);
			chest.setStack(13, ProBow.core());
			if (i > 0) chest.setStack(15, new ItemStack(Items.ENDER_PEARL));
			when(world.getBlockEntity(any())).thenReturn(chest);
			cachesWith(state).prepareWorkshop(0, 0, 0, new Random(i));
			assertTrue(state.pendingRewards.isEmpty());
			if (i == 0) assertTrue(chest.getStack(15).isEmpty());
			else if (chest.getStack(15).isOf(Items.CHORUS_FRUIT)) sawFruit = true;
			else assertTrue(chest.getStack(15).isOf(Items.ENDER_PEARL));
			chest.setStack(15, ItemStack.EMPTY);
			cachesWith(UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries))).prepareWorkshop(0, 0, 0, new Random(i));
			assertTrue(chest.getStack(15).isEmpty());
		}
		assertTrue(sawFruit);
	}

	@Test
	public void oldWorkshopsReplaceOnlyTheMarkedRewardAndKeepBooks() {
		var old = new NbtCompound();
		old.putLongArray("Workshops", new long[]{0L});
		old.putLongArray("PendingPearls", new long[0]);
		old.putLongArray("PendingRewards", new long[0]);
		old.putLongArray("PendingBookChunks", new long[0]);
		when(world.isChunkLoaded(any(BlockPos.class))).thenReturn(true);
		ItemStack marked = new ItemStack(Items.HEART_OF_THE_SEA);
		UndergroundItems.mark(marked, "TcUhcEscapeStone");
		for (ItemStack original : List.of(marked, new ItemStack(Items.HEART_OF_THE_SEA), new ItemStack(Items.ENDER_PEARL), ItemStack.EMPTY)) {
			var state = UndergroundCaches.Visited.read(old);
			var chest = new ChestBlockEntity(BlockPos.ORIGIN, Blocks.CHEST.getDefaultState());
			UndergroundCaches.nameChest(chest, UndergroundCaches.Kind.CORE);
			chest.setStack(15, original);
			chest.setStack(UndergroundCaches.BOOK_SLOT, new ItemStack(Items.ENCHANTED_BOOK));
			when(world.getBlockEntity(any())).thenReturn(chest);
			cachesWith(state).prepareWorkshop(0, 0, 0, new Random(42));
			assertTrue(ItemStack.areEqual(original == marked ? new ItemStack(Items.CHORUS_FRUIT) : original, chest.getStack(15)));
			assertTrue(chest.getStack(13).isEmpty());
			assertTrue(chest.getStack(UndergroundCaches.BOOK_SLOT).isOf(Items.ENCHANTED_BOOK));
			chest.setStack(15, ItemStack.EMPTY);
			var saved = UndergroundCaches.Visited.read(state.writeNbt(new NbtCompound(), registries));
			assertTrue(saved.pendingFruit.isEmpty());
			cachesWith(saved).prepareWorkshop(0, 0, 0, new Random(42));
			assertTrue(chest.getStack(15).isEmpty());
		}
	}

	private CraftingInventory table(ItemStack bow, int... slots) {
		CraftingInventory table = new CraftingInventory(mock(ScreenHandler.class), 3, 3);
		table.setStack(4, bow);
		for (int slot : slots) table.setStack(slot, ProBow.core());
		return table;
	}

	@Test
	public void bothLayoutsPreserveTheBowAndConsumeOnePerSlot() {
		ItemStack base = kit().get(3);
		base.setDamage(57);
		for (int[] slots : new int[][]{{0,3,6}, {2,5,8}, {0,1,2}, {6,7,8}}) {
			CraftingInventory grid = table(base.copy(), slots);
			ItemStack output = RecipeProBow.craft(grid);
			assertFalse(output.isEmpty());
			assertTrue(output.getName().getString().contains(slots[1] == 3 || slots[1] == 5 ? "三连发" : "多重射击"));
			assertEquals(57, output.getDamage());
			assertEquals(1, EnchantmentHelper.getLevel(enchantments.getOrThrow(Enchantments.INFINITY), output));
			assertTrue(RecipeProBow.craft(table(output, 0, 3, 6)).isEmpty());
			grid.getStack(slots[0]).setCount(3);
			me.fallenbreath.tcuhc.recipe.ArmorRepairCrafting.consumeInputs(grid);
			assertEquals(2, grid.getStack(slots[0]).getCount());
			assertTrue(grid.getStack(4).isEmpty());
			assertTrue(grid.getStack(slots[1]).isEmpty());
			assertTrue(grid.getStack(slots[2]).isEmpty());
		}
		assertTrue(ProBow.canUpgrade(base));
	}

	@Test
	public void rejectsWrongCoresWrongLayoutsAndOtherModes() {
		ItemStack bow = new ItemStack(Items.BOW);
		assertTrue(RecipeProBow.craft(new CraftingInventory(mock(ScreenHandler.class), 2, 2)).isEmpty());
		assertTrue(RecipeProBow.craft(table(bow, 0, 3)).isEmpty());
		assertTrue(RecipeProBow.craft(table(bow, 0, 1, 3)).isEmpty());
		assertTrue(RecipeProBow.craft(table(bow, 0, 1, 2, 3)).isEmpty());
		CraftingInventory grid = table(bow, 0, 1, 2);
		assertFalse(RecipeProBow.craft(grid).isEmpty());
		grid.setStack(1, new ItemStack(Items.AMETHYST_SHARD));
		grid.getStack(1).set(DataComponentTypes.CUSTOM_NAME, ProBow.core().getName());
		assertTrue(RecipeProBow.craft(grid).isEmpty());
		when(UhcGameManager.instance.getOptions().getOptionValue("gameMode")).thenReturn(UhcGameManager.EnumMode.NORMAL);
		assertTrue(RecipeProBow.craft(table(bow, 0, 3, 6)).isEmpty());
	}

	@Test
	public void burstAddsShotsOnTicksFourAndEightAndStops() {
		when(player.getWorld()).thenReturn(world);
		when(player.isAlive()).thenReturn(true);
		ArgumentCaptor<Task> action = ArgumentCaptor.forClass(Task.class);
		try (MockedConstruction<ArrowEntity> arrows = mockConstruction(ArrowEntity.class)) {
			ProBow.fire(ProBow.upgrade(kit().get(3), ProBow.Branch.BURST), arrow, player);
			verify(UhcGameManager.instance).addTask(action.capture());
			Task task = action.getValue();
			for (int tick = 1; tick <= 8; tick++) {
				task.onUpdate();
				assertEquals(tick / 4, arrows.constructed().size());
			}
			assertTrue(task.hasFinished());
			for (ArrowEntity extra : arrows.constructed()) {
				verify(extra).setVelocity(1.0, 0.0, 0.0, 1.0F, 0.0F);
				verify(extra).addCommandTag(ProBow.PRO_ARROW);
				verify(world).spawnEntity(extra);
			}
		}
		assertProArrowImpact();
	}

	@Test
	public void deadShooterCannotFinishBurst() {
		when(player.getWorld()).thenReturn(world);
		ProBow.fire(ProBow.upgrade(kit().get(3), ProBow.Branch.BURST), arrow, player);
		ArgumentCaptor<Task> task = ArgumentCaptor.forClass(Task.class);
		verify(UhcGameManager.instance).addTask(task.capture());
		for (int i = 0; i < 4; i++) task.getValue().onUpdate();
		assertTrue(task.getValue().hasFinished());
		verify(world, never()).spawnEntity(any());
	}

	@Test
	public void spreadAddsSymmetricShotsWithThreeByThreeTunnels() {
		when(player.getWorld()).thenReturn(world);
		try (MockedConstruction<ArrowEntity> arrows = mockConstruction(ArrowEntity.class)) {
			ProBow.fire(ProBow.upgrade(kit().get(3), ProBow.Branch.SPREAD), arrow, player);
			assertEquals(2, arrows.constructed().size());
			double angle = Math.toRadians(12);
			for (int i = 0; i < 2; i++) {
				ArrowEntity extra = arrows.constructed().get(i);
				verify(extra).setVelocity(Math.cos(angle), 0, (i == 0 ? -1 : 1) * Math.sin(angle), 1F, 0F);
				verify(extra).addCommandTag(UndergroundMode.ARROW);
				verify(extra).addCommandTag(ProBow.PRO_ARROW);
				verify(world).spawnEntity(extra);
			}
		}
		assertProArrowImpact();
	}

	private void assertProArrowImpact() {
		Set<BlockPos> removed = new HashSet<>();
		when(world.breakBlock(any(), eq(false))).thenAnswer(call -> removed.add(((BlockPos)call.getArgument(0)).toImmutable()));
		assertTrue(UndergroundMode.detonate(arrow, new BlockHitResult(hit, Direction.WEST, BlockPos.ofFloored(hit), false)));
		verify(world).createExplosion(arrow, hit.x, hit.y, hit.z, 1.0F, World.ExplosionSourceType.TNT);
		BlockPos center = BlockPos.ofFloored(hit).east(2);
		for (int dy = -1; dy <= 1; dy++) {
			for (int dz = -1; dz <= 1; dz++) {
				assertTrue(removed.contains(center.add(0, dy, dz)));
			}
		}
		assertTrue(removed.stream().allMatch(pos -> Math.abs(pos.getY() - center.getY()) <= 1
				&& Math.abs(pos.getZ() - center.getZ()) <= 1));
	}
}
