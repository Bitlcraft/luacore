package com.luacore.runtime;

import com.luacore.runtime.dsl.ContentDefinition;
import com.luacore.runtime.model.AnimationController;
import com.luacore.runtime.model.BlockbenchModel;
import com.luacore.runtime.model.BlockbenchParser;
import com.luacore.runtime.model.MolangEngine;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BlockbenchAndMolangTest {

    @Test
    void molangArithmeticQueriesFunctionsAndVariables() {
        MolangEngine.MolangContext ctx = new MolangEngine.MolangContext();
        ctx.animTime = 0.5;
        ctx.lifeTime = 2.0;
        ctx.health = 10.0;
        ctx.maxHealth = 20.0;
        ctx.isMoving = true;

        assertEquals(14.0, MolangEngine.eval("2 + 3 * 4", ctx), 1e-6);
        assertEquals(20.0, MolangEngine.eval("(2 + 3) * 4", ctx), 1e-6);
        assertEquals(-7.5, MolangEngine.eval("-3.5 - 4", ctx), 1e-6);

        // Bedrock / Blockbench degree-based trigonometry
        assertEquals(1.0, MolangEngine.eval("math.sin(90)", ctx), 1e-5);
        assertEquals(0.0, MolangEngine.eval("math.cos(90)", ctx), 1e-5);
        assertEquals(15.0, MolangEngine.eval("math.sin(query.anim_time * 180) * 15", ctx), 1e-5);
        assertEquals(5.0, MolangEngine.eval("math.clamp(12, 0, 5)", ctx), 1e-6);
        assertEquals(15.0, MolangEngine.eval("math.lerp(10, 20, 0.5)", ctx), 1e-6);

        // Queries & ternary operator
        assertEquals(100.0, MolangEngine.eval("q.is_moving ? 100 : 10", ctx), 1e-6);
        ctx.isMoving = false;
        assertEquals(10.0, MolangEngine.eval("q.is_moving ? 100 : 10", ctx), 1e-6);
        assertEquals(0.5, MolangEngine.eval("query.health / query.max_health", ctx), 1e-6);

        // Multi-statement Molang with local variable + return
        assertEquals(36.0, MolangEngine.eval("v.tmp = query.life_time * 3; return v.tmp * v.tmp", ctx), 1e-6);

        // Invalid expressions fail safely to 0 without throwing
        assertEquals(0.0, MolangEngine.eval("(((broken syntax", ctx), 1e-6);
        assertEquals(0.0, MolangEngine.eval("", ctx), 1e-6);
        assertEquals(0.0, MolangEngine.eval(null, ctx), 1e-6);
    }

    @Test
    void parseBedrockGeoAndAnimationsAndJavaJson() {
        String bedrockGeo = """
                {
                  "format_version": "1.12.0",
                  "minecraft:geometry": [
                    {
                      "description": {
                        "identifier": "geometry.test_bot",
                        "texture_width": 64,
                        "texture_height": 64
                      },
                      "bones": [
                        {
                          "name": "body",
                          "pivot": [0, 12, 0],
                          "cubes": [
                            { "origin": [-4, 12, -4], "size": [8, 12, 8], "uv": [0, 0] }
                          ]
                        },
                        {
                          "name": "head",
                          "parent": "body",
                          "pivot": [0, 24, 0],
                          "cubes": [
                            { "origin": [-3, 24, -3], "size": [6, 6, 6], "uv": [0, 20] }
                          ]
                        },
                        {
                          "name": "left_leg",
                          "parent": "body",
                          "pivot": [2, 12, 0],
                          "cubes": [
                            { "origin": [0, 0, -2], "size": [4, 12, 4], "uv": [24, 0] }
                          ]
                        }
                      ]
                    }
                  ]
                }
                """;
        String bedrockAnim = """
                {
                  "format_version": "1.8.0",
                  "animations": {
                    "animation.test_bot.idle": {
                      "loop": true,
                      "animation_length": 2.0,
                      "bones": {
                        "body": {
                          "position": {
                            "0.0": [0, 0, 0],
                            "1.0": [0, 2, 0],
                            "2.0": [0, 0, 0]
                          }
                        }
                      }
                    },
                    "animation.test_bot.attack": {
                      "loop": false,
                      "animation_length": 1.0,
                      "bones": {
                        "body": {
                          "rotation": {
                            "0.0": { "vector": [0, 0, 0], "lerp_mode": "linear" },
                            "0.5": { "vector": [45, 0, 0], "lerp_mode": "step" },
                            "1.0": { "vector": [0, 0, 0], "lerp_mode": "linear" }
                          }
                        }
                      },
                      "sound_effects": {
                        "0.4": { "effect": "minecraft:entity.blaze.shoot" }
                      },
                      "particle_effects": {
                        "0.5": { "effect": "minecraft:flame", "locator": "hand" }
                      },
                      "timeline": {
                        "0.8": "strike_hit"
                      }
                    }
                  }
                }
                """;

        BlockbenchModel geo = BlockbenchParser.parseAuto("test:bot", "bot.geo.json", bedrockGeo);
        assertEquals("bedrock_geo", geo.format());
        assertEquals(64, geo.textureWidth());
        assertEquals(1, geo.rootBones().size());
        assertEquals("body", geo.rootBones().get(0).name());
        assertEquals(2, geo.rootBones().get(0).children().size());

        Map<String, BlockbenchModel.AnimationClip> anims = BlockbenchParser.parseBedrockAnimations(bedrockAnim);
        BlockbenchModel full = geo.withMergedAnimations(anims);
        assertTrue(full.hasAnimations());
        assertTrue(full.findAnimation("idle").isPresent());
        assertTrue(full.findAnimation("attack").isPresent());
        assertEquals(3, full.findAnimation("attack").orElseThrow().events().size());
        assertNotNull(full.toJavaBlockItemJson("test:entity/bot").get("elements"));

        // Java Block/Item .json format
        String javaModel = """
                {
                  "texture_size": [32, 32],
                  "elements": [
                    {
                      "name": "crystal",
                      "from": [4, 2, 4],
                      "to": [12, 14, 12],
                      "rotation": { "angle": 45, "axis": "y", "origin": [8, 8, 8] },
                      "faces": {
                        "north": { "uv": [0, 0, 8, 12], "texture": "#0" },
                        "up": { "uv": [8, 0, 16, 8], "texture": "#0" }
                      }
                    }
                  ],
                  "display": {
                    "gui": { "rotation": [30, 225, 0], "scale": [0.625, 0.625, 0.625] }
                  }
                }
                """;
        BlockbenchModel jm = BlockbenchParser.parseAuto("test:crystal", "crystal.json", javaModel);
        assertEquals("java_json", jm.format());
        assertEquals(1, jm.rootBones().size());
        assertEquals(1, jm.rootBones().get(0).cubes().size());
        assertEquals(45f, jm.rootBones().get(0).cubes().get(0).rotationDeg().y(), 1e-4f);
        assertTrue(jm.displayTransforms().containsKey("gui"));
    }

    @Test
    void animationControllerStateMachineBlendingEventsAndProceduralFallback() {
        String geoJson = """
                {
                  "format_version": "1.12.0",
                  "minecraft:geometry": [{
                    "description": { "identifier": "geometry.anim_test", "texture_width": 32, "texture_height": 32 },
                    "bones": [
                      { "name": "body", "pivot": [0, 12, 0], "cubes": [] },
                      { "name": "head", "parent": "body", "pivot": [0, 24, 0], "cubes": [] },
                      { "name": "left_leg", "parent": "body", "pivot": [2, 12, 0], "cubes": [] }
                    ]
                  }]
                }
                """;
        String animJson = """
                {
                  "animations": {
                    "idle": {
                      "loop": true,
                      "animation_length": 2.0,
                      "bones": {
                        "body": { "position": { "0.0": [0, 0, 0], "1.0": [0, 4, 0], "2.0": [0, 0, 0] } }
                      }
                    },
                    "attack": {
                      "loop": false,
                      "animation_length": 1.0,
                      "bones": {
                        "body": { "position": { "0.0": [0, 10, 0], "1.0": [0, 10, 0] } }
                      },
                      "sound_effects": { "0.3": { "effect": "minecraft:entity.iron_golem.attack" } },
                      "timeline": { "0.6": "deal_damage" }
                    }
                  }
                }
                """;
        BlockbenchModel model = BlockbenchParser.parseAuto("test:m", "m.geo.json", geoJson)
                .withMergedAnimations(BlockbenchParser.parseBedrockAnimations(animJson));

        AnimationController ctrl = new AnimationController();
        MolangEngine.MolangContext ctx = new MolangEngine.MolangContext();
        ctx.headXRot = 12.0;
        ctx.headYRot = -25.0;

        // Auto-select idle when stationary
        ctrl.selectAutomaticState(model, false, false, false, false, false, false, false, false);
        assertEquals("idle", ctrl.activeClipName());

        ctrl.advance(model, 0.5f);
        var idlePose = ctrl.evaluatePose(model, ctx, 1.5f, 0.8f);
        assertEquals(2.0f, idlePose.get("body").position().y(), 0.05f);
        // Procedural fallback drives head & left_leg because idle clip didn't animate them
        assertEquals(12.0f, idlePose.get("head").rotationDeg().x(), 1e-3f);
        assertEquals(-25.0f, idlePose.get("head").rotationDeg().y(), 1e-3f);
        assertNotNull(idlePose.get("left_leg"));

        // Manual attack with 0.2s blend + timeline event crossings
        ctrl.play("attack", 1.0f, BlockbenchModel.LoopMode.ONCE, true, 0.2f);
        var ev1 = ctrl.advance(model, 0.1f);
        assertTrue(ev1.isEmpty());
        // Mid-blend (0.1 / 0.2 = 50% between idle y=2 and attack y=10 -> ~6.0)
        var blendedPose = ctrl.evaluatePose(model, ctx, 0f, 0f);
        assertEquals(6.0f, blendedPose.get("body").position().y(), 0.25f);

        // Advance past 0.3s sound and 0.6s script timeline events
        var ev2 = ctrl.advance(model, 0.6f);
        assertEquals(2, ev2.size());
        assertEquals("sound", ev2.get(0).kind());
        assertEquals("minecraft:entity.iron_golem.attack", ev2.get(0).value());
        assertEquals("script", ev2.get(1).kind());
        assertEquals("deal_damage", ev2.get(1).value());

        // Advance to finish
        ctrl.advance(model, 0.5f);
        assertTrue(ctrl.isFinished());
    }

    @Test
    void parseAllStarterPackRealBbmodelFiles() throws Exception {
        // Resolve repo root from runtime/ subproject working directory
        Path modelsDir = Path.of("..", "examples", "starter-pack", "assets", "my_pack", "models").normalize();
        if (!Files.isDirectory(modelsDir)) {
            modelsDir = Path.of("examples", "starter-pack", "assets", "my_pack", "models").normalize();
        }
        assertTrue(Files.isDirectory(modelsDir), "Starter-pack models directory must exist: " + modelsDir.toAbsolutePath());

        List<String> expectedModels = List.of(
                "entity/ember_golem.bbmodel",
                "entity/ember_bolt.bbmodel",
                "block/arcane_pedestal.bbmodel",
                "item/ruby_crown.bbmodel"
        );
        for (String rel : expectedModels) {
            Path file = modelsDir.resolve(rel);
            assertTrue(Files.isRegularFile(file), "Missing .bbmodel: " + rel);
            String json = Files.readString(file, StandardCharsets.UTF_8);
            BlockbenchModel m = BlockbenchParser.parseAuto("my_pack:" + rel, rel, json);
            assertEquals("bbmodel", m.format(), "Format mismatch for " + rel);
            assertFalse(m.rootBones().isEmpty(), "Model has no bones: " + rel);
            assertFalse(m.embeddedTextures().isEmpty(), "Model has no embedded Base64 texture: " + rel);
            assertTrue(m.embeddedTextures().get(0).pngBytes().length > 32, "PNG bytes too small: " + rel);
        }

        // Verify ember_golem specifically has idle, walk, roar animations & timeline effects
        String golemJson = Files.readString(modelsDir.resolve("entity/ember_golem.bbmodel"), StandardCharsets.UTF_8);
        BlockbenchModel golem = BlockbenchParser.parseAuto("my_pack:ember_golem", "ember_golem.bbmodel", golemJson);
        assertTrue(golem.findAnimation("idle").isPresent());
        assertTrue(golem.findAnimation("walk").isPresent());
        var roar = golem.findAnimation("roar");
        assertTrue(roar.isPresent());
        assertEquals(2, roar.get().events().size());

        AnimationController ctrl = new AnimationController();
        ctrl.play("idle", 1f, BlockbenchModel.LoopMode.LOOP, false, 0f);
        ctrl.advance(golem, 0.4f);
        var pose = ctrl.evaluatePose(golem, new MolangEngine.MolangContext(), 0f, 0f);
        assertFalse(pose.isEmpty());
    }

    @Test
    void entityDefCarrierKeyMappingCoversAllArchetypes() {
        Map<String, String> expected = Map.ofEntries(
                Map.entry("monster", "monster"),
                Map.entry("boss", "boss"),
                Map.entry("animal", "animal"),
                Map.entry("tamable", "animal"),
                Map.entry("passive", "passive"),
                Map.entry("npc", "npc"),
                Map.entry("merchant", "npc"),
                Map.entry("flying", "flying"),
                Map.entry("aquatic", "aquatic"),
                Map.entry("projectile", "projectile"),
                Map.entry("vehicle", "vehicle"),
                Map.entry("display", "display"),
                Map.entry("area_effect", "display")
        );
        for (var e : expected.entrySet()) {
            ContentDefinition.EntityDef def = new ContentDefinition.EntityDef(
                    "my_pack:test_" + e.getKey(), ContentDefinition.RegistrationMode.AUTO,
                    e.getKey(), "Test", 0.8f, 1.8f, 1.5f, 1.0f, 0.5f,
                    false, true, false, true, false, 5, 64, 3,
                    ContentDefinition.EntityAttributesDef.DEFAULT,
                    null, null, null, null, null, null, null, null, null,
                    null, List.of(), null, true, List.of(), List.of(), List.of(),
                    null, null, null, List.of(), List.of()
            );
            assertEquals(e.getValue(), def.carrierKey(), "Archetype " + e.getKey());
        }
    }

    @Test
    void curioDefSlotMatchingTrinketMappingAndJeiCategorySpec() {
        ContentDefinition.CurioDef ring = new ContentDefinition.CurioDef(
                List.of("ring", "necklace"), true, 20, "keep",
                true, false, false, 1, 0, List.of(), Map.of("charm", 1),
                null, true, "auto", null, null, 1.0f
        );
        assertTrue(ring.matchesCuriosSlot("ring"));
        assertTrue(ring.matchesCuriosSlot("necklace"));
        assertFalse(ring.matchesCuriosSlot("back"));
        assertTrue(ring.matchesTrinketsSlot("hand", "ring"));
        assertTrue(ring.matchesTrinketsSlot("offhand", "ring"));
        assertTrue(ring.matchesTrinketsSlot("chest", "necklace"));
        assertFalse(ring.matchesTrinketsSlot("feet", "shoes"));
        assertEquals("right_arm", ring.resolvedAttachBone());

        ContentDefinition.CurioDef wings = new ContentDefinition.CurioDef(
                List.of("back"), true, 10, "default",
                false, false, false, 0, 0, List.of(), Map.of(),
                "my_pack:item/wings.bbmodel", true, "auto", new float[]{0f, 0.1f, 0.2f}, null, 1.2f
        );
        assertTrue(wings.matchesTrinketsSlot("chest", "cape"));
        assertTrue(wings.matchesTrinketsSlot("chest", "back"));
        assertEquals("body", wings.resolvedAttachBone());

        var cat = new com.luacore.runtime.dsl.JeiCategorySpec.CategoryDef(
                "my_pack:ruby_infuser", "<red>Ruby Infusion</red>", "my_pack:ruby_infuser",
                List.of(), 148, 60, null, 0, 0, 256, 256,
                List.of(new com.luacore.runtime.dsl.JeiCategorySpec.SlotLayout("in_a", "input", "item", 18, 18, 1000, true)),
                List.of(new com.luacore.runtime.dsl.JeiCategorySpec.ArrowSpec("arrow", 72, 19, 60)),
                List.of(new com.luacore.runtime.dsl.JeiCategorySpec.TextLabelSpec(74, 46, "{energy} FE ({time}s)", 0, false, true))
        );
        assertEquals(List.of("my_pack:ruby_infuser"), cat.catalysts());
        assertEquals("2,500 FE (3.0s)", com.luacore.runtime.dsl.JeiCategorySpec.interpolate(
                cat.labels().get(0).text(), Map.of("energy", "2,500", "time", "3.0")));
    }

    @Test
    void modelBoundsDetectJavaBlockSpaceVsBedrockOriginAndStripBom() {
        // 1. Java [0..16] block .bbmodel (centered around (8, y, 8)) with leading UTF-8 BOM
        String javaSpaceBbmodel = "\uFEFF" + """
                {
                  "meta": { "model_format": "free", "box_uv": false },
                  "resolution": { "width": 64, "height": 64 },
                  "elements": [
                    { "name": "base", "from": [1, 0, 1], "to": [15, 16, 15], "origin": [8, 0, 8], "uuid": "u1" }
                  ],
                  "outliner": [
                    { "name": "altar_base", "origin": [8, 0, 8], "children": ["u1"] }
                  ]
                }
                """;
        BlockbenchModel altar = BlockbenchParser.parseAuto("test:altar", "altar.bbmodel", javaSpaceBbmodel);
        assertTrue(altar.isJavaBlockSpace(), "Java [0..16] block model must detect isJavaBlockSpace=true");
        assertEquals(8.0f, altar.bounds().centerX(), 1e-4f);
        assertEquals(8.0f, altar.bounds().centerY(), 1e-4f);
        assertEquals(8.0f, altar.bounds().centerZ(), 1e-4f);

        // 2. Bedrock / entity [-8..8] model (centered around (0, y, 0))
        String bedrockSpaceBbmodel = """
                {
                  "meta": { "model_format": "bedrock", "box_uv": false },
                  "resolution": { "width": 64, "height": 64 },
                  "elements": [
                    { "name": "pillar", "from": [-6, 0, -6], "to": [6, 20, 6], "origin": [0, 0, 0], "uuid": "u2" }
                  ],
                  "outliner": [
                    { "name": "pedestal", "origin": [0, 0, 0], "children": ["u2"] }
                  ]
                }
                """;
        BlockbenchModel pedestal = BlockbenchParser.parseAuto("test:pedestal", "pedestal.bbmodel", bedrockSpaceBbmodel);
        assertFalse(pedestal.isJavaBlockSpace(), "Bedrock [-6..6] model must NOT detect isJavaBlockSpace");
        assertEquals(0.0f, pedestal.bounds().centerX(), 1e-4f);
        assertEquals(10.0f, pedestal.bounds().centerY(), 1e-4f);
        assertEquals(0.0f, pedestal.bounds().centerZ(), 1e-4f);

        // 3. Armor bone bounds detection (waist-at-0 chestplate body [0.5..11.8] vs pelvis [-4.8..2.8])
        String armorBbmodel = """
                {
                  "meta": { "model_format": "free", "box_uv": false },
                  "resolution": { "width": 64, "height": 64 },
                  "elements": [
                    { "name": "chest", "from": [-4.5, 0.5, -2.7], "to": [4.5, 11.8, 2.7], "origin": [0, 0, 0], "uuid": "c1" },
                    { "name": "belt", "from": [-4.7, -4.8, -2.8], "to": [4.7, 2.8, 2.8], "origin": [0, 0, 0], "uuid": "c2" }
                  ],
                  "outliner": [
                    { "name": "body", "origin": [0, 0, 0], "children": ["c1"] },
                    { "name": "pelvis", "origin": [0, 0, 0], "children": ["c2"] }
                  ]
                }
                """;
        BlockbenchModel armor = BlockbenchParser.parseAuto("test:armor", "armor.bbmodel", armorBbmodel);
        assertFalse(armor.isJavaBlockSpace());
        BlockbenchModel.ModelBounds bodyBounds = armor.boneBounds("body");
        assertTrue(bodyBounds.minY() >= -1.0f && bodyBounds.maxY() > 4.0f);
        BlockbenchModel.ModelBounds pelvisBounds = armor.boneBounds("pelvis");
        assertTrue(pelvisBounds.centerY() > -4.0f);
    }
}
