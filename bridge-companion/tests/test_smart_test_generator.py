"""Tests for Smart Test Generator."""

from __future__ import annotations

from bridge_companion.smart_test_generator import SmartTestGenerator, TestGenerationReport


def test_smart_test_generator_parses_java_source():
    """Verify test generator discovers Items, Blocks, and Event listeners from Java source."""
    generator = SmartTestGenerator()
    sample_source = """
    package com.example.mod;
    import net.minecraft.item.Item;
    import net.minecraft.block.Block;

    public class ModItems {
        public static final Item MAGIC_WAND = register(new Item(new Item.Settings().maxCount(1)));
        public static final Item TELEPORT_STAFF = new Item(new Item.Settings().maxDamage(250));
        public static final Block RUBY_BLOCK = register(new Block(AbstractBlock.Settings.create()));
    }
    """

    report = generator.generate_from_source(
        java_source_code=sample_source,
        mod_id="example_mod",
        file_path="src/main/java/com/example/mod/ModItems.java",
    )

    assert isinstance(report, TestGenerationReport)
    assert report.total_generated >= 4
    assert report.integration_tests_count >= 2
    assert report.e2e_tests_count >= 2

    test_ids = {t.test_id for t in report.tests}
    assert "test_example_mod_magic_wand_give_and_components" in test_ids
    assert "test_example_mod_ruby_block_place_and_inspect" in test_ids

    # Export to pytest string
    pytest_code = generator.export_python_pytest(report)
    assert "def test_example_mod_magic_wand_give_and_components" in pytest_code
    assert "DeterministicTestHarness" in pytest_code
    assert "comparison_op=" in pytest_code
    assert "operator=" not in pytest_code
