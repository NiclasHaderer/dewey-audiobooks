import (
	"bytes"
	"encoding/json"
	"fmt"
	"reflect"
)

type UUID = string

type Date string

// A list that may not be null, so its nil is written as []
type List[T any] []T

func (l List[T]) MarshalJSON() ([]byte, error) {
	if l == nil {
		return []byte("[]"), nil
	}
	return json.Marshal([]T(l))
}

func (List[T]) notNull() {}

// A map that may not be null, so its nil is written as {}
type Map[K comparable, V any] map[K]V

func (m Map[K, V]) MarshalJSON() ([]byte, error) {
	if m == nil {
		return []byte("{}"), nil
	}
	return json.Marshal(map[K]V(m))
}

func (Map[K, V]) notNull() {}

// An unset Patch is left out of the JSON, a set one is written with its value, null included
type Patch[T any] struct {
	Set   bool
	Value T
}

func (p Patch[T]) IsZero() bool { return !p.Set }

func (p Patch[T]) MarshalJSON() ([]byte, error) { return json.Marshal(p.Value) }

// A Patch is only ever read from a request body someone typed, and a decoder's DisallowUnknownFields does not reach
// past a custom UnmarshalJSON, so the nested value has to check its fields itself. That is also why List and Map have
// no UnmarshalJSON of their own: it would read the items without the check.
//
// A null is only taken where the value may be null. json would otherwise leave a string empty or a number zero, and
// the server would then store that.
func (p *Patch[T]) UnmarshalJSON(data []byte) error {
	if string(bytes.TrimSpace(data)) == "null" && !mayBeNull[T]() {
		return &json.UnmarshalTypeError{Value: "null", Type: reflect.TypeFor[T]()}
	}
	p.Set = true
	decoder := json.NewDecoder(bytes.NewReader(data))
	decoder.DisallowUnknownFields()
	return decoder.Decode(&p.Value)
}

func marshalVariant(discriminator string, tag string, value any) ([]byte, error) {
	fields, err := json.Marshal(value)
	if err != nil {
		return nil, err
	}
	if fields[0] != '{' {
		return nil, fmt.Errorf("the %q variant is %s, not an object", tag, fields)
	}
	head, err := json.Marshal(map[string]string{discriminator: tag})
	if err != nil || string(fields) == "{}" {
		return head, err
	}
	return append(append(head[:len(head)-1], ','), fields[1:]...), nil
}

// The variant is then read with a plain json.Unmarshal, which skips the discriminator as a field the variant does not
// have. A strict decoder would refuse it, and DisallowUnknownFields does not reach past an UnmarshalJSON anyway, so a
// union is always read leniently, even from a request body someone typed.
func variantTag(data []byte, discriminator string) (string, error) {
	var fields map[string]json.RawMessage
	if err := json.Unmarshal(data, &fields); err != nil {
		return "", err
	}
	raw, ok := fields[discriminator]
	if !ok {
		return "", fmt.Errorf("the %q that tells which variant this is is missing", discriminator)
	}
	var tag string
	err := json.Unmarshal(raw, &tag)
	return tag, err
}

func mayBeNull[T any]() bool {
	var value T
	if _, notNull := any(value).(interface{ notNull() }); notNull {
		return false
	}
	switch reflect.TypeFor[T]().Kind() {
	case reflect.Pointer, reflect.Interface, reflect.Slice, reflect.Map:
		return true
	}
	return false
}
