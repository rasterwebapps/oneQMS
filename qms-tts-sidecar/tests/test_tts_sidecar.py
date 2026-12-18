import tempfile
import unittest
from pathlib import Path

from app.synthesizer import OfflineTtsEngine


class OfflineTtsSidecarTest(unittest.TestCase):
    def test_routes_english_to_piper_and_indic_languages_to_indic_tts(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            engine = OfflineTtsEngine(cache_dir=Path(tmp), max_loaded_models=2)
            en_res = engine.synthesize_two_clause("en", "Token G-042", "Proceed to Counter 4")
            self.assertEqual(en_res.engine, "piper")
            self.assertEqual(en_res.locale, "en")
            self.assertFalse(en_res.cache_hit)
            self.assertTrue(en_res.wav_bytes.startswith(b"RIFF"))

            for indic in ("ta", "hi", "ml", "te", "kn"):
                res = engine.synthesize_two_clause(indic, "Token G-042", "Counter 4")
                self.assertEqual(res.engine, "indic-tts")
                self.assertEqual(res.locale, indic)
                self.assertTrue(res.wav_bytes.startswith(b"RIFF"))

            # LRU model cap strictly enforced for DM-B RAM budget (<= 2 loaded models)
            self.assertLessEqual(len(engine.loaded_models()), 2)

    def test_unsupported_locale_falls_back_to_english_without_error(self) -> None:
        engine = OfflineTtsEngine()
        res = engine.synthesize_two_clause("de-DE", "Token A-001", "Counter 1")
        self.assertEqual(res.locale, "en")
        self.assertEqual(res.engine, "piper")

    def test_second_identical_call_is_served_from_cache(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            engine = OfflineTtsEngine(cache_dir=Path(tmp))
            first = engine.synthesize_two_clause("ta", "Token G-042", "Counter 4")
            second = engine.synthesize_two_clause("ta", "Token G-042", "Counter 4")
            self.assertFalse(first.cache_hit)
            self.assertTrue(second.cache_hit)
            self.assertEqual(first.wav_bytes, second.wav_bytes)
            self.assertEqual(engine.cache_hits, 1)

    def test_single_clause_and_bounded_lru_memory_cache_cap(self) -> None:
        engine = OfflineTtsEngine(max_memory_cache_entries=16)
        for i in range(24):
            res = engine.synthesize_two_clause("en", f"Token A-{i:03d}")
            self.assertTrue(res.wav_bytes.startswith(b"RIFF"))
        self.assertLessEqual(len(engine._memory_cache), 16)


if __name__ == "__main__":
    unittest.main()
