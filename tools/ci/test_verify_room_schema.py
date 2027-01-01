import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from verify_room_schema import RoomSchemaError, validate_room_schema


def valid_schema():
    return {
        "database": {
            "version": 2,
            "entities": [
                {
                    "tableName": "chat_messages",
                    "fields": [
                        {"columnName": field}
                        for field in ("id", "conversationId", "role", "content", "createdAt", "source")
                    ],
                },
                {
                    "tableName": "chat_attachments",
                    "fields": [
                        {"columnName": field}
                        for field in (
                            "id", "messageId", "displayName", "mimeType",
                            "sizeBytes", "sha256", "relativePath", "createdAt"
                        )
                    ],
                    "foreignKeys": [{
                        "table": "chat_messages",
                        "onDelete": "CASCADE",
                        "onUpdate": "NO ACTION",
                        "columns": ["messageId"],
                        "referencedColumns": ["id"],
                    }],
                    "indices": [
                        {"name": "index_chat_attachments_messageId", "columnNames": ["messageId"]},
                        {"name": "index_chat_attachments_createdAt", "columnNames": ["createdAt"]},
                    ],
                },
            ],
        }
    }


class VerifyRoomSchemaTest(unittest.TestCase):
    def test_accepts_version_two_attachment_schema(self):
        validate_room_schema(valid_schema())

    def test_rejects_wrong_version(self):
        schema = valid_schema()
        schema["database"]["version"] = 1
        with self.assertRaises(RoomSchemaError):
            validate_room_schema(schema)

    def test_rejects_missing_attachment_field(self):
        schema = valid_schema()
        schema["database"]["entities"][1]["fields"] = [
            field for field in schema["database"]["entities"][1]["fields"]
            if field["columnName"] != "sha256"
        ]
        with self.assertRaises(RoomSchemaError):
            validate_room_schema(schema)

    def test_rejects_missing_cascade_foreign_key(self):
        schema = valid_schema()
        schema["database"]["entities"][1]["foreignKeys"][0]["onDelete"] = "NO ACTION"
        with self.assertRaises(RoomSchemaError):
            validate_room_schema(schema)

    def test_rejects_missing_attachment_index(self):
        schema = valid_schema()
        schema["database"]["entities"][1]["indices"].pop()
        with self.assertRaises(RoomSchemaError):
            validate_room_schema(schema)


if __name__ == "__main__":
    unittest.main()
