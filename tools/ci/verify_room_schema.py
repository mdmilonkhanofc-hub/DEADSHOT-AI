#!/usr/bin/env python3
"""Verify the exported Room schema contains the reviewed chat attachment migration."""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path
from typing import Any


class RoomSchemaError(ValueError):
    """Raised when the exported Room schema violates the chat persistence contract."""


def validate_room_schema(document: dict[str, Any]) -> None:
    database = document.get("database")
    if not isinstance(database, dict):
        raise RoomSchemaError("Room schema is missing its database object.")
    if database.get("version") != 2:
        raise RoomSchemaError(
            f"Expected Room schema version 2; got {database.get('version')!r}."
        )

    entities = database.get("entities")
    if not isinstance(entities, list):
        raise RoomSchemaError("Room schema is missing its entity list.")
    by_table = {
        entity.get("tableName"): entity
        for entity in entities
        if isinstance(entity, dict) and isinstance(entity.get("tableName"), str)
    }

    expected_fields = {
        "chat_messages": {
            "id", "conversationId", "role", "content", "createdAt", "source"
        },
        "chat_attachments": {
            "id", "messageId", "displayName", "mimeType",
            "sizeBytes", "sha256", "relativePath", "createdAt"
        },
    }
    for table_name, required_fields in expected_fields.items():
        entity = by_table.get(table_name)
        if entity is None:
            raise RoomSchemaError(f"Room schema is missing table {table_name}.")
        fields = entity.get("fields")
        if not isinstance(fields, list):
            raise RoomSchemaError(f"Room schema table {table_name} is missing fields.")
        actual_fields = {
            field.get("columnName")
            for field in fields
            if isinstance(field, dict)
        }
        missing = sorted(required_fields - actual_fields)
        if missing:
            raise RoomSchemaError(
                f"Room table {table_name} is missing required columns: {', '.join(missing)}."
            )

    attachment = by_table["chat_attachments"]
    foreign_keys = attachment.get("foreignKeys", [])
    valid_foreign_key = any(
        isinstance(item, dict)
        and item.get("table") == "chat_messages"
        and item.get("onDelete") == "CASCADE"
        and item.get("onUpdate") == "NO ACTION"
        and item.get("columns") == ["messageId"]
        and item.get("referencedColumns") == ["id"]
        for item in foreign_keys
    )
    if not valid_foreign_key:
        raise RoomSchemaError(
            "chat_attachments must reference chat_messages(id) with ON DELETE CASCADE."
        )

    indices = attachment.get("indices", [])
    expected_indices = {
        "index_chat_attachments_messageId": ["messageId"],
        "index_chat_attachments_createdAt": ["createdAt"],
    }
    for index_name, columns in expected_indices.items():
        if not any(
            isinstance(item, dict)
            and item.get("name") == index_name
            and item.get("columnNames") == columns
            for item in indices
        ):
            raise RoomSchemaError(
                f"Room schema is missing index {index_name} on {columns}."
            )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("schema", type=Path)
    args = parser.parse_args()
    try:
        document = json.loads(args.schema.read_text(encoding="utf-8"))
        validate_room_schema(document)
    except (OSError, json.JSONDecodeError, RoomSchemaError) as error:
        print(f"Room schema validation failed: {error}", file=sys.stderr)
        return 1
    print("Room schema validation passed: version 2 attachment fields, foreign key and indices.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
