import { BipoUpdate } from '@bipopush/react-native';

import { AppExample } from './AppExample';

// Change the color, run `npx bipopush release` and press "Check for update" in the app.
// Green #c5f467 · Blue #d9f3ff · Orange #ffc98f · Purple #d3c1ff
export default function App() {
  return (
    <>
      <AppExample color="#ffffff" />
      <BipoUpdate />
    </>
  );
}
