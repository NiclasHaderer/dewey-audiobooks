package io.dewey.openapi

import io.dewey.openapi.client.go.GENERATED_HEADER
import io.dewey.openapi.client.go.generateGoClient
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class GoGenerationTest {
    private val generated =
        generatedFiles { fileWriter ->
            testRoutes()
            generateGoClient(
                packageName = "client",
                importPath = "example.com/generated/client",
                savePath = "",
                fileWriter = fileWriter,
                cleanDistPackage = false,
            )
        }

    private fun words(text: String) = text.trim().replace("\\s+".toRegex(), " ")

    @Test
    fun `every model gets a file of its own in the models package`() {
        assertEquals(
            listOf(
                "client.go",
                "models/generic_route.go",
                "models/generic_route2.go",
                "models/generic_route3.go",
                "models/list_route.go",
                "models/map_route.go",
                "models/pair.go",
                "models/set_route.go",
                "models/types.go",
                "runtime.go",
            ),
            generated.keys.sorted(),
        )
        assertContains(generated.getValue("models/set_route.go"), "package models\n")
    }

    @Test
    fun `a generic model becomes a generic struct`() {
        assertContains(
            words(generated.getValue("models/generic_route.go")),
            words(
                """
                type GenericRoute[T any] struct {
                    Name Pair[string, UUID] `json:"name"`
                    SomeParam T `json:"someParam"`
                }
                """,
            ),
        )
    }

    @Test
    fun `a patch property is a Patch left out while unset, a nullable one a pointer`() {
        assertContains(
            words(generated.getValue("models/map_route.go")),
            words(
                """
                type MapRoute struct {
                    Name bool `json:"name"`
                    SomeParam Map[string, UUID] `json:"someParam"`
                    Note Patch[*string] `json:"note,omitzero"`
                    Label Patch[string] `json:"label,omitzero"`
                    Lookup Patch[map[string]UUID] `json:"lookup,omitzero"`
                    Hint *string `json:"hint"`
                }
                """,
            ),
        )
    }

    @Test
    fun `a method takes the path, then the required query, then the body`() {
        assertContains(
            words(generated.getValue("client.go")),
            words(
                """
                func (c *Client) V5(ctx context.Context, path models.UUID, name string, someParam models.List[int32], body models.GenericRoute2[models.Date, models.UUID]) (models.GenericRoute3[time.Time], error) {
                    query := url.Values{}
                    query.Set("name", queryValue(name))
                    for _, item := range someParam {
                        query.Add("someParam", queryValue(item))
                    }
                    r := request{
                        method: "POST",
                        path: "/" + pathValue(path) + "/V5",
                        query: query,
                        body: body,
                        hasBody: true,
                        secured: false,
                    }
                """,
            ),
        )
    }

    @Test
    fun `the event socket is left out`() {
        assertFalse("Listen" in generated.getValue("client.go"))
    }

    @Test
    fun `a sealed class is a struct around its variant that writes and reads the tag`() {
        val subjects =
            generatedFiles { fileWriter ->
                subjectRoutes()
                generateGoClient(
                    packageName = "client",
                    importPath = "example.com/generated/client",
                    savePath = "",
                    fileWriter = fileWriter,
                    cleanDistPackage = false,
                )
            }
        assertEquals(
            GENERATED_HEADER +
                """
                package models

                import (
                	"encoding/json"
                	"fmt"
                )

                type Subject struct {
                	Value interface{ isSubject() }
                }

                func (u Subject) MarshalJSON() ([]byte, error) {
                	switch value := u.Value.(type) {
                	case SubjectEverything:
                		return marshalVariant("type", "everything", value)
                	case *SubjectEverything:
                		return marshalVariant("type", "everything", value)
                	case SubjectFileChange:
                		return marshalVariant("type", "file-change", value)
                	case *SubjectFileChange:
                		return marshalVariant("type", "file-change", value)
                	case SubjectLibrary:
                		return marshalVariant("type", "library", value)
                	case *SubjectLibrary:
                		return marshalVariant("type", "library", value)
                	}
                	return nil, fmt.Errorf("Subject holds %T, which is none of its variants", u.Value)
                }

                func (u *Subject) UnmarshalJSON(data []byte) error {
                	tag, err := variantTag(data, "type")
                	if err != nil {
                		return err
                	}
                	switch tag {
                	case "everything":
                		var value SubjectEverything
                		err = json.Unmarshal(data, &value)
                		u.Value = value
                	case "file-change":
                		var value SubjectFileChange
                		err = json.Unmarshal(data, &value)
                		u.Value = value
                	case "library":
                		var value SubjectLibrary
                		err = json.Unmarshal(data, &value)
                		u.Value = value
                	default:
                		return fmt.Errorf("%q is none of the variants of Subject", tag)
                	}
                	return err
                }

                """.trimIndent(),
            subjects["models/subject.go"],
        )
        assertContains(subjects.getValue("models/subject_file_change.go"), "func (SubjectFileChange) isSubject() {}")
        assertContains(
            words(subjects.getValue("models/subject_holder.go")),
            words("Subject Subject `json:\"subject\"` Previous *Subject `json:\"previous\"` All List[Subject]"),
        )
    }
}
