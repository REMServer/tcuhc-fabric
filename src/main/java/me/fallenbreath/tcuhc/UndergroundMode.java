package me.fallenbreath.tcuhc;

import me.fallenbreath.tcuhc.util.Position;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.sound.BlockSoundGroup;
import net.minecraft.enchantment.Enchantments;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.Entity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.damage.DamageTypes;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.Text;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Difficulty;
import net.minecraft.world.World;
import net.minecraft.world.border.WorldBorder;
import org.jetbrains.annotations.Nullable;

public final class UndergroundMode {
	public static final int START_MAX_Y = 100;
	public static final int FINAL_MIN_Y = -64;
	public static final int FINAL_MAX_Y = -24;
	// Leave a floor above all five possible bedrock layers.
	private static final int LOWEST_SPAWN_Y = FINAL_MIN_Y + 6;

	public static int ceiling(int elapsed, int duration) {
		double progress = MathHelper.clamp((double) elapsed / Math.max(1, duration), 0.0, 1.0);
		return START_MAX_Y - (int) Math.floor((START_MAX_Y - FINAL_MAX_Y) * progress);
	}

	static final String BOW = "TcUhcTunnelBow";
	static final String ARROW = "tcuhc.tunnel_arrow";

	static final int SPAWN_LAYERS = 15;

	// Stack individual rooms around the team anchor, keeping the five-block shells separate.
	static BlockPos spawnSite(BlockPos anchor, int index, int member) {
		int height = -44 + 5 * Math.floorMod(index * 7, SPAWN_LAYERS);
		int offset = 8 * (member / SPAWN_LAYERS);
		return new BlockPos(anchor.getX() - Integer.signum(anchor.getX()) * offset, height,
				anchor.getZ() - Integer.signum(anchor.getZ()) * offset);
	}

	private UndergroundMode() {}

	public static boolean active() {
		UhcGameManager game = UhcGameManager.instance;
		return game != null && game.isGamePlaying() && !game.hasGameEnded()
				&& UhcGameManager.getGameMode() == UhcGameManager.EnumMode.UNDERGROUND;
	}

	static void maintainEffects() {
		if (!active()) return;
		for (ServerPlayerEntity player : UhcGameManager.instance.getServerPlayerManager().getPlayerList()) {
			maintainEffect(player, StatusEffects.NIGHT_VISION, 0);
			// Jump Boost II clears two full blocks but not three.
			maintainEffect(player, StatusEffects.JUMP_BOOST, 1);
		}
	}

	private static void maintainEffect(ServerPlayerEntity player, RegistryEntry<StatusEffect> effect, int amplifier) {
		StatusEffectInstance current = player.getStatusEffect(effect);
		// Renew before night vision starts pulsing, without replacing stronger effects.
		if (current == null || current.getAmplifier() < amplifier
				|| (current.getAmplifier() == amplifier && current.getDuration() <= 15 * 20)) {
			player.addStatusEffect(new StatusEffectInstance(effect, 30 * 20, amplifier, false, false, false));
		}
	}

	public static boolean safeFall(float distance) {
		return distance <= 5.0F && active();
	}

	public static float fallDamage(float vanillaDamage) {
		return active() ? vanillaDamage / 3.0F : vanillaDamage;
	}

	public static void giveKit(ServerPlayerEntity player) {
		player.setExperienceLevel(100);
		player.setExperiencePoints(0);
		ItemStack pick = new ItemStack(Items.DIAMOND_PICKAXE);
		var enchantments = player.getRegistryManager().getWrapperOrThrow(RegistryKeys.ENCHANTMENT);
		pick.addEnchantment(enchantments.getOrThrow(Enchantments.EFFICIENCY), 100);
		ItemStack bow = new ItemStack(Items.BOW);
		UndergroundItems.describe(bow, "爆破弓");
		UndergroundItems.mark(bow, BOW);
		bow.addEnchantment(enchantments.getOrThrow(Enchantments.INFINITY), 1);
		player.giveItemStack(pick);
		player.giveItemStack(new ItemStack(Items.TNT, 64));
		player.giveItemStack(new ItemStack(Items.FLINT_AND_STEEL));
		player.giveItemStack(bow);
		player.giveItemStack(new ItemStack(Items.ARROW));
		player.giveItemStack(FinalCircleCompass.create(UhcGameManager.instance.getUndergroundFinalCenter()));
		player.sendMessage(Text.literal("终圈指南针指向本局最终圈心。拿在主手或副手可查看距离和下挖提示。"), false);
		player.sendMessage(Text.literal("寻找绿色立柱、紫水晶顶的工坊，每座有一枚升级核心。工作台中央放弓，三枚核心竖排三连发，横排多重射击。"), false);
	}

	// Keep the original horizontal destination when possible, even after the border shrinks.
	public static BlockPos respawn(ServerWorld world, ServerPlayerEntity player, @Nullable Position requested) {
		BlockPos origin = requested != null && requested.dimension == World.OVERWORLD
				? BlockPos.ofFloored(requested.pos) : player.getSpawnPointPosition();
		if (origin == null) origin = player.getBlockPos();
		WorldBorder border = world.getWorldBorder();
		int x = MathHelper.clamp(origin.getX(), MathHelper.ceil(border.getBoundWest()) + 2, MathHelper.floor(border.getBoundEast()) - 3);
		int z = MathHelper.clamp(origin.getZ(), MathHelper.ceil(border.getBoundNorth()) + 2, MathHelper.floor(border.getBoundSouth()) - 3);
		int top = Math.min(30, UhcGameManager.instance.getUndergroundCeiling() - 2);
		BlockPos assigned = player.getSpawnPointPosition();
		int y = assigned == null ? origin.getY() : assigned.getY();
		if (y < LOWEST_SPAWN_Y || y > top) {
			// Redistribute players whose own layer has closed instead of clamping everyone to the ceiling.
			y = LOWEST_SPAWN_Y + Math.floorMod(player.getId(), top - LOWEST_SPAWN_Y + 1);
		}
		for (BlockPos pos : BlockPos.iterateOutwards(new BlockPos(x, y, z), 3, 2, 3)) {
			if (pos.getY() < LOWEST_SPAWN_Y || pos.getY() > top || !border.contains(pos) || !world.isAir(pos) || !world.isAir(pos.up())) continue;
			BlockState floor = world.getBlockState(pos.down());
			if (floor.isOpaqueFullCube(world, pos.down()) && !floor.isOf(Blocks.MAGMA_BLOCK) && !world.isSkyVisible(pos)) {
				return pos.toImmutable();
			}
		}

		// Build a dry, lit pocket when the spawn has been destroyed or flooded.
		BlockPos feet = new BlockPos(x, y, z);
		for (BlockPos pos : BlockPos.iterate(feet.add(-1, -1, -1), feet.add(1, 2, 1))) {
			if (pos.equals(feet) || pos.equals(feet.up())) continue;
			BlockState state = world.getBlockState(pos);
			if (!state.hasBlockEntity() && state.getHardness(world, pos) >= 0 && !state.isOpaqueFullCube(world, pos)) {
				world.setBlockState(pos, Blocks.STONE.getDefaultState());
			}
		}
		world.setBlockState(feet.up(2), Blocks.SEA_LANTERN.getDefaultState());
		world.setBlockState(feet.down(), Blocks.STONE.getDefaultState());
		world.setBlockState(feet, Blocks.AIR.getDefaultState());
		world.setBlockState(feet.up(), Blocks.AIR.getDefaultState());
		return feet;
	}

	public static void markArrow(ItemStack bow, Entity arrow) {
		if (UndergroundItems.marked(bow, BOW) && active()) arrow.addCommandTag(ARROW);
	}

	public static boolean isTunnelArrow(Entity entity) {
		return entity.getCommandTags().contains(ARROW) && active();
	}

	private static boolean isExplosion(DamageSource source) {
		return source.isOf(DamageTypes.EXPLOSION) || source.isOf(DamageTypes.PLAYER_EXPLOSION);
	}

	private static boolean isBowExplosion(DamageSource source) {
		return source.getSource() instanceof PersistentProjectileEntity arrow && isExplosion(source) && isTunnelArrow(arrow);
	}

	// Scale the hit after vanilla difficulty, without changing blast radius, knockback or tunneling.
	public static float combatDamage(DamageSource source, float amount) {
		if (isBowExplosion(source)) {
			return amount * UhcGameManager.instance.getOptions().getFloatOptionValue("undergroundBowDamageMultiplier");
		}
		if (source.isOf(DamageTypes.PLAYER_ATTACK) && source.getSource() instanceof PlayerEntity && active()) {
			return amount * UhcGameManager.instance.getOptions().getFloatOptionValue("undergroundMeleeDamageMultiplier");
		}
		return amount;
	}

	public static DamageSource explosionSource(PlayerEntity target, DamageSource source) {
		Entity direct = source.getSource();
		boolean tnt = direct instanceof TntEntity && isExplosion(source) && active();
		if (!tnt && !isBowExplosion(source)) return source;

		// Vanilla treats the owner as their own teammate. Only remove attribution for
		// that victim, so other players still get PvP, team and kill-credit checks.
		if (source.getAttacker() == target) source = target.getDamageSources().explosion(direct, null);
		if (target.getWorld().getDifficulty() != Difficulty.PEACEFUL) return source;

		// PlayerEntity.damage zeros difficulty-scaled damage on Peaceful. Keep the
		// original blast amount and type so armor, shields and spawn protection apply.
		return new DamageSource(source.getTypeRegistryEntry(), direct, source.getAttacker()) {
			@Override
			public boolean isScaledWithDifficulty() {
				return false;
			}
		};
	}

	public static boolean detonate(Entity arrow, HitResult hit) {
		if (!(arrow instanceof PersistentProjectileEntity) || arrow.getWorld().isClient || arrow.isRemoved()
				|| hit.getType() == HitResult.Type.MISS || !isTunnelArrow(arrow)) return false;
		Vec3d impact = hit.getPos();
		Vec3d direction = arrow.getVelocity().normalize();
		boolean pro = arrow.getCommandTags().contains(ProBow.PRO_ARROW);
		arrow.discard();
		arrow.getWorld().createExplosion(arrow, impact.x, impact.y, impact.z, pro ? 1.0F : 1.5F, World.ExplosionSourceType.TNT);
		if (hit.getType() == HitResult.Type.BLOCK) carve(arrow.getWorld(), impact, direction);
		return true;
	}

	// Explosions alone barely dent deepslate. Sample the flight line past the impact
	// and clear a walkable cross section, including where the line crosses a cave.
	private static void carve(World world, Vec3d impact, Vec3d direction) {
		// All bow variants clear the same 3x3 cross section per arrow.
		final int radius = 1;
		BlockPos previous = null;
		for (int step = 0; step < 12; step++) {
			BlockPos center = BlockPos.ofFloored(impact.add(direction.multiply(0.25 + step * 0.5)));
			if (center.equals(previous)) continue;
			previous = center;
			if (world.getBlockState(center).getHardness(world, center) < 0) break;
			for (BlockPos pos : BlockPos.iterate(center.add(-radius, -radius, -radius), center.add(radius, radius, radius))) {
				BlockState state = world.getBlockState(pos);
				if (!state.isAir() && state.getHardness(world, pos) >= 0 && state.getFluidState().isEmpty()
						&& !state.hasBlockEntity() && !state.isOf(Blocks.TNT)) {
					world.breakBlock(pos, false);
				}
			}
		}
	}

	static boolean canExcavate(ServerWorld world, BlockPos pos) {
		BlockState state = world.getBlockState(pos);
		if (state.isAir()) return true;
		BlockSoundGroup sound = state.getSoundGroup();
		return !state.hasBlockEntity() && state.getFluidState().isEmpty() && state.getHardness(world, pos) >= 0
				&& state.getBlock().getBlastResistance() <= 6.01F
				&& (state.isIn(BlockTags.BASE_STONE_OVERWORLD) || state.isIn(BlockTags.DIRT)
					|| state.isIn(BlockTags.SAND) || state.isIn(BlockTags.REPLACEABLE)
					|| sound == BlockSoundGroup.STONE || sound == BlockSoundGroup.DEEPSLATE
					|| sound == BlockSoundGroup.GRAVEL || sound == BlockSoundGroup.TUFF);
	}
}
