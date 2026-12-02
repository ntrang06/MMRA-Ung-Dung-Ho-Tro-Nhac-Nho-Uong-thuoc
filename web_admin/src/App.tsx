import "./shared/styles/App.css";
import { AdminGuard } from "./app/AdminGuard";

export function App() {
  return <AdminGuard />;
}

export default App;
