// SIGNALIS Android port - mod "Auto aim" ("autoaim=true" in mobile.ini).
// While Elster aims, the aim stick is pointed at an enemy she can see; the game's own lock-on, crosshair, damage and
// ammunition stay as they are. The game's lock-on for sticks only takes enemies within 5 degrees of the gun (PlayerAim,
// AlternateListVersion), which is hard to reach with a thumb on glass. The player still fires.
// Which enemy: the nearest in free sight. Sleeping ones count as farther away, downed ones (like in the game) too, dead ones
// never. The chosen one is kept until it is dead, hidden or clearly farther away than another. Pushing the aim stick picks
// the enemy in that direction; where none is, the stick aims freely.
using UnityEngine;

public static class PortAutoAim
{
	public static bool on;
	/// <summary>The enemy aimed at now, or null (for tests).</summary>
	public static CharacterAimPoint Target { get { return target; } }

	private const float Turn = 44f;       // PlayerAim limits the gun to 45 degrees off the body and turns the body with x % y: fastest here
	private const float Stick = 35f;      // how far beside the stick an enemy may be
	private const float Asleep = 25f, Down = 12f, Keep = 6f; // units; a room is about 64 wide
	private static readonly Collider[] found = new Collider[64];
	private static CharacterAimPoint target;
	private static PlayerAim aim;
	private static float next;

	/// <summary>Called by CharacterAction after it has read the sticks.</summary>
	public static void Apply(ref Vector2 peek)
	{
		if (!on || !PlayerState.aiming || PlayerState.gameState != PlayerState.gameStates.play || EideticModule.fotoMode || PlayerAim.freeAim || InventoryManager.EquippedWeapon == null)
		{
			target = null; next = 0f;
			return;
		}
		if (!aim) aim = Object.FindObjectOfType<PlayerAim>();
		Transform muzzle = PlayerAttack.muzzle;
		if (!aim || !aim.character || !muzzle) { target = null; return; }
		bool stick = peek.magnitude > 0.2f;
		// "quick" aims only while the stick is pushed: pointing it here would never let go
		if (!stick && PlayerAttack.AimType == PlayerAttack.aimType.quick) { target = null; return; }
		if (stick || Time.time >= next || !Valid(target, muzzle))
		{
			next = Time.time + 0.1f;
			target = Choose(muzzle, stick ? peek : Vector2.zero);
		}
		if (!target) return;
		peek = Towards(target.TargetPoint.position - muzzle.position, aim, Cheats.tankMode);
	}

	/// <summary>The stick position that turns Elster and her gun to this direction.</summary>
	private static Vector2 Towards(Vector2 to, PlayerAim aim, bool tank)
	{
		Vector3 own = aim.character.InverseTransformDirection(to);
		float angle = Mathf.Clamp(Mathf.Atan2(own.x, own.z) * Mathf.Rad2Deg, -Turn, Turn) * Mathf.Deg2Rad;
		if (tank) return new Vector2(Mathf.Sin(angle) / Mathf.Max(1f, aim.TankAimMultiplier), 0f);
		Vector3 world = aim.character.TransformDirection(new Vector3(Mathf.Sin(angle), 0f, Mathf.Cos(angle)));
		return new Vector2(world.x, world.y).normalized;
	}

	private static bool Valid(CharacterAimPoint p, Transform muzzle)
	{
		if (!p || !p.isActiveAndEnabled || !p.TargetPoint) return false;
		EnemyController e = p.GetComponent<EnemyController>();
		if (e && e.state == EnemyController.enemystate.dead) return false;
		return !Physics.Linecast(muzzle.position, p.TargetPoint.position, aim.blockerMask);
	}

	private static CharacterAimPoint Choose(Transform muzzle, Vector2 stick)
	{
		int n = Physics.OverlapSphereNonAlloc(muzzle.position, aim.lockOnRadius, found, aim.enemyMask);
		CharacterAimPoint best = null;
		float least = float.MaxValue;
		for (int i = 0; i < n; i++)
		{
			CharacterAimPoint p = found[i].GetComponent<CharacterAimPoint>();
			found[i] = null;
			if (!p || p == best || !Valid(p, muzzle)) continue;
			Vector2 to = p.TargetPoint.position - muzzle.position;
			float score = to.magnitude;
			if (stick != Vector2.zero)
			{
				float beside = Vector2.Angle(stick, to);
				if (beside > Stick) continue;
				score += beside;
			}
			else
			{
				EnemyController e = p.GetComponent<EnemyController>();
				if (e && (e.staggerType == EnemyController.hurtState.critical || e.staggerType == EnemyController.hurtState.fire)) score += Down;
				else if (e && e.state == EnemyController.enemystate.sleep) score += Asleep;
				if (p == target) score -= Keep;
			}
			if (score < least) { least = score; best = p; }
		}
		return best;
	}
}
