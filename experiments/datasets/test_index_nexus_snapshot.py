from contextlib import closing
import hashlib
import json
from pathlib import Path
import sqlite3
import tempfile
import unittest

from index_nexus_snapshot import import_admissions, refresh, summary


class NexusIndexTest(unittest.TestCase):
    def test_explicit_zero_incremental_updates_and_expiring_fingerprints(self):
        with tempfile.TemporaryDirectory() as location:
            source = Path(location) / "source.sqlite"
            with closing(sqlite3.connect(source)) as writer, writer:
                writer.executescript("""
                    CREATE TABLE images(image_id INTEGER PRIMARY KEY, uri TEXT, size_bytes INT, width INT,
                      height INT, mime_type TEXT, active INT, favorite INT, tags_text TEXT);
                    CREATE TABLE fusion_image_profiles(image_id INTEGER PRIMARY KEY, rating INT, metadata_json TEXT);
                    CREATE TABLE fusion_image_fingerprints(image_id INTEGER PRIMARY KEY, sha256 TEXT,
                      perceptual_hash TEXT, source_size_bytes INT);
                    INSERT INTO images VALUES (1,'content://nexus/example/1',20,960,1280,'image/png',1,0,'silk'),
                      (2,'content://nexus/example/2',20,512,512,'image/png',1,0,'');
                    INSERT INTO fusion_image_profiles VALUES (1,5,'{"precision_overall_set":true,"precision_overall_score":0}'), (2,0,'{}');
                """)
                digest = "a" * 64
                writer.execute("INSERT INTO fusion_image_fingerprints VALUES (1,?,?,20)", (digest, "77"))
            original_hash = hashlib.sha256(source.read_bytes()).hexdigest()
            with closing(sqlite3.connect(":memory:")) as index:
                with closing(sqlite3.connect(source.as_uri() + "?mode=ro", uri=True)) as original:
                    original.execute("PRAGMA query_only=ON")
                    self.assertEqual(refresh(original, index, "private"), 2)
                    self.assertEqual(refresh(original, index, "private"), 0)
                    entry = {"scope": "private", "image_id": 1, "sha256": digest, "competency": "identity",
                             "permission": "OWNER_AUTHORIZED", "provenance": "fixture consent record"}
                    import_admissions(index, "private", [json.dumps(entry)])
                    report = summary(index, "private")
                    self.assertEqual(report["manual_appreciation_scores"], 1)
                    self.assertEqual(report["explicit_zero_scores"], 1)
                    self.assertEqual(report["admitted_unique_by_competency"], {"identity": 1})
                    self.assertEqual(hashlib.sha256(source.read_bytes()).hexdigest(), original_hash)
                with closing(sqlite3.connect(source)) as updated, updated:
                    updated.execute("UPDATE images SET size_bytes=21 WHERE image_id=1")
                with closing(sqlite3.connect(source.as_uri() + "?mode=ro", uri=True)) as new_snapshot:
                    self.assertEqual(refresh(new_snapshot, index, "private"), 1)
                    self.assertEqual(summary(index, "private")["admitted_unique_by_competency"], {})

    def test_precision_authority_never_uses_legacy_or_automatic_rating(self):
        with closing(sqlite3.connect(":memory:")) as source, closing(sqlite3.connect(":memory:")) as index:
            source.executescript("""
                CREATE TABLE images(image_id INTEGER PRIMARY KEY, uri TEXT, size_bytes INT, width INT,
                  height INT, mime_type TEXT, active INT, favorite INT, tags_text TEXT);
                CREATE TABLE fusion_image_profiles(image_id INTEGER PRIMARY KEY, rating INT, metadata_json TEXT);
            """)
            profiles = [
                ({"precision_overall_set": True, "precision_overall_score": 87}, 87),
                ({"precision_overall_set": True, "precision_overall_score": 0}, 0),
                ({"precision_overall_set": False, "precision_overall_score": 90}, None),
                ({"precision_overall_set": True}, None),
                ({"precision_overall_set": True, "precision_overall_score": True}, None),
                ({"precision_overall_set": True, "precision_overall_score": 101}, None),
                ({"precision_overall_set": 1, "precision_overall_score": 75}, None),
                ({"aesthetic_score": 99, "automatic_artwork_rating": 5}, None),
                ({"precision_overall_set": True, "precision_overall_score": 100}, 100),
                ({"precision_overall_set": True, "precision_overall_score": "80"}, None),
            ]
            for image_id, (metadata, expected) in enumerate(profiles, 1):
                source.execute("INSERT INTO images VALUES (?, ?,20,960,1280,'image/png',1,0,'')",
                               (image_id, f"content://nexus/test/{image_id}"))
                source.execute("INSERT INTO fusion_image_profiles VALUES (?,5,?)",
                               (image_id, json.dumps(metadata)))
            source.commit()
            self.assertEqual(refresh(source, index, "scope"), len(profiles))
            scores = [r[0] for r in index.execute("SELECT appreciation FROM source_image ORDER BY image_id")]
            self.assertEqual(scores, [expected for _, expected in profiles])
            self.assertEqual(summary(index, "scope")["manual_appreciation_scores"], 3)
            source.execute("UPDATE fusion_image_profiles SET metadata_json=? WHERE image_id=1",
                           (json.dumps({"precision_overall_set": False, "precision_overall_score": 87}),))
            source.commit()
            self.assertEqual(refresh(source, index, "scope"), 1)
            self.assertEqual(summary(index, "scope")["manual_appreciation_scores"], 2)
            self.assertEqual(refresh(source, index, "scope"), 0)


if __name__ == "__main__":
    unittest.main()
